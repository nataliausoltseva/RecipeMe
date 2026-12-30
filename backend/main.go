package main

import (
	"crypto/rand"
	"database/sql"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"

	"github.com/gorilla/mux"
	_ "github.com/mattn/go-sqlite3"
)

type Portion struct {
	ID          int     `json:"id"`
	Value       float32 `json:"value"`
	Measurement string  `json:"measurement"`
	RecipeID    int     `json:"recipe_id"`
}

type Ingredient struct {
	ID          int     `json:"id"`
	Name        string  `json:"name"`
	Measurement string  `json:"measurement"`
	Value       float32 `json:"value"`
	RecipeID    int     `json:"recipe_id"`
	SortOrder   int     `json:"sortOrder"`
}

type Method struct {
	ID          int          `json:"id"`
	Value       string       `json:"value"`
	SortOrder   int          `json:"sortOrder"`
	RecipeID    int          `json:"recipe_id"`
	Ingredients []Ingredient `json:"ingredients,omitempty"`
}

type Image struct {
	ID        int    `json:"id"`
	Url       string `json:"url"`
	Filename  string `json:"filename"`
	RecipeID  int    `json:"recipe_id"`
	SortOrder int    `json:"sortOrder"`
}

type Equipment struct {
	ID        int    `json:"id"`
	Name      string `json:"name"`
	SortOrder int    `json:"sortOrder"`
	RecipeID  int    `json:"recipe_id"`
}

type Recipe struct {
	ID           int          `json:"id"`
	Name         string       `json:"name"`
	Portion      *Portion     `json:"portion"`
	Image        *Image       `json:"image"`
	Images       []Image      `json:"images,omitempty"`
	Url          string       `json:"url"`
	Ingredients  []Ingredient `json:"ingredients"`
	Methods      []Method     `json:"methods"`
	CreatedAt    string       `json:"createdAt"`
	LastEditedAt string       `json:"lastEditedAt"`
	Type         string       `json:"type"`
	SortOrder    int          `json:"sortOrder"`
	Dividers     []Divider    `json:"dividers"`
	Equipments   []Equipment  `json:"equipments"`
}

type Divider struct {
	ID          int          `json:"id"`
	Title       string       `json:"title"`
	RecipeID    int          `json:"recipe_id"`
	Ingredients []Ingredient `json:"ingredients,omitempty"`
	Methods     []Method     `json:"methods,omitempty"`
	SortOrder   int          `json:"sortOrder"`
}

var recipes []Recipe
var db *sql.DB

func getRecipes(w http.ResponseWriter, r *http.Request) {
	queryParams := r.URL.Query()
	searchString := queryParams.Get("search")
	sortKey := queryParams.Get("sortKey")
	sortDirection := queryParams.Get("sortDirection")

	if sortDirection == "" {
		sortDirection = "DESC"
	}

	if sortKey == "" {
		sortKey = "sortOrder"
	}

	var rows *sql.Rows
	var err error
	query := "SELECT * FROM recipes"

	if searchString != "" {
		searchPattern := "%" + searchString + "%"
		query += fmt.Sprintf(" WHERE recipes.name LIKE '%s'", searchPattern)
	}

	if sortKey != "" && sortKey != "portion" {
		query += fmt.Sprintf(" ORDER BY %s %s", sortKey, sortDirection)
	}

	rows, err = db.Query(query)

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	defer rows.Close()

	var recipes []Recipe

	for rows.Next() {
		var recipe Recipe
		recipe.Ingredients = []Ingredient{}
		recipe.Methods = []Method{}

		// Scan the current row
		rows.Scan(
			&recipe.ID,
			&recipe.Name,
			&recipe.Url,
			&recipe.CreatedAt,
			&recipe.LastEditedAt,
			&recipe.Type,
			&recipe.SortOrder,
		)

		recipe.Ingredients = getRecipeIngredients(recipe.ID, searchString)
		recipe.Methods = getRecipeMethods(recipe.ID)
		recipe.Portion = getRecipePortion(recipe.ID)
		recipe.Image = getRecipeCoverImage(recipe.ID)
		recipe.Dividers = getRecipeDividers(recipe.ID)
		recipe.Equipments = getRecipeEquipments(recipe.ID)

		recipes = append(recipes, recipe)
	}
	ingredientNamesString := queryParams.Get("ingredientNames")
	if ingredientNamesString != "" {
		ingredientNames := strings.Split(ingredientNamesString, ",")
		lowerIngredientNames := make([]string, len(ingredientNames))
		for i, name := range ingredientNames {
			lowerIngredientNames[i] = strings.ToLower(name)
		}

		var filteredRecieps []Recipe
	outerLoop:
		for _, recipe := range recipes {
			for _, ingredient := range recipe.Ingredients {
				lowerValue := strings.ToLower(ingredient.Name)
				for _, v := range lowerIngredientNames {
					if v == lowerValue {
						filteredRecieps = append(filteredRecieps, recipe)
						continue outerLoop
					}
				}
			}
		}
		if sortKey == "portion" {
			json.NewEncoder(w).Encode(sortRecipesByPortion(filteredRecieps, sortDirection))
			return
		}
		json.NewEncoder(w).Encode(filteredRecieps)
	} else {
		if sortKey == "portion" {
			json.NewEncoder(w).Encode(sortRecipesByPortion(recipes, sortDirection))
			return
		}
		json.NewEncoder(w).Encode(recipes)
	}
}

func sortRecipesByPortion(recipes []Recipe, sortDirection string) []Recipe {
	var isAscending = sortDirection == "asc"
	sort.Slice(recipes, func(i, j int) bool {
		if recipes[i].Portion == nil && recipes[j].Portion != nil {
			return false // Place i after j
		}
		if recipes[i].Portion != nil && recipes[j].Portion == nil {
			return true // Place i before j
		}
		if recipes[i].Portion != nil && recipes[j].Portion != nil {
			if isAscending {
				return recipes[i].Portion.Value < recipes[j].Portion.Value
			}
			return recipes[i].Portion.Value > recipes[j].Portion.Value
		}
		return false // Keep order unchanged for two nils
	})

	return recipes
}

func getRecipe(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["id"]
	if !ok {
		http.Error(w, "Missing ID parameter", http.StatusInternalServerError)
		return
	}

	id, _ := strconv.Atoi(idStr)

	json.NewEncoder(w).Encode(getRecipeById(id))
}

func getRecipeById(id int) Recipe {
	row := db.QueryRow(`
		SELECT * FROM recipes WHERE id = ?
	`, id)

	var recipe Recipe

	row.Scan(
		&recipe.ID,
		&recipe.Name,
		&recipe.Url,
		&recipe.CreatedAt,
		&recipe.LastEditedAt,
		&recipe.Type,
		&recipe.SortOrder,
	)

	recipe.Ingredients = getRecipeIngredients(id, "")
	recipe.Methods = getRecipeMethods(id)
	recipe.Portion = getRecipePortion(id)
	recipe.Images = getRecipeImages(id)
	if len(recipe.Images) > 0 {
		cover := recipe.Images[0]
		recipe.Image = &cover
	}
	recipe.Dividers = getRecipeDividers(id)
	recipe.Equipments = getRecipeEquipments(id)

	return recipe
}

func createRecipe(w http.ResponseWriter, r *http.Request) {
	var recipe Recipe
	json.NewDecoder(r.Body).Decode(&recipe)

	existingRecipes := getAllRecipes()

	sortOrder := max(1+len(existingRecipes), 1)
	var name = ""
	if recipe.Name != "" {
		name = recipe.Name
	}

	var url = ""
	if recipe.Url != "" {
		url = recipe.Url
	}

	var recipeType = ""
	if recipe.Type != "" {
		recipeType = recipe.Type
	}

	stmt, err := db.Prepare(`
		INSERT INTO recipes(name, url, createdAt, lastEditedAt,  type, sortOrder) VALUES(?,?,?,?,?,?)
	`)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	now := time.Now()
	result, err := stmt.Exec(name, url, now.Format("2006-01-02 15:04:05"), now.Format("2006-01-02 15:04:05"), recipeType, sortOrder)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	recipeId, _ := result.LastInsertId()
	json.NewEncoder(w).Encode(getRecipeById(int(recipeId)))
}

func updateRecipe(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["id"]

	id, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	var recipe Recipe
	json.NewDecoder(r.Body).Decode(&recipe)
	stmt, err := db.Prepare(`
		UPDATE recipes
		SET name = ?,
			url = ?,
			lastEditedAt = ?,
			type = ?
		WHERE id = ?
	`)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	_, err = stmt.Exec(
		recipe.Name,
		recipe.Url,
		time.Now().Format("2006-01-02 15:04:05"),
		recipe.Type,
		id,
	)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	recipe.Ingredients = getRecipeIngredients(id, "")
	recipe.Methods = getRecipeMethods(id)
	recipe.Portion = getRecipePortion(id)
	recipe.Images = getRecipeImages(id)
	if len(recipe.Images) > 0 {
		cover := recipe.Images[0]
		recipe.Image = &cover
	}
	recipe.Dividers = getRecipeDividers(id)
	recipe.Equipments = getRecipeEquipments(id)

	json.NewEncoder(w).Encode(recipe)
}

func updateRecipeLastEdited(recipeId int) {
	_, err := db.Exec(`
		UPDATE recipes SET lastEditedAt = ? WHERE id = ?
	`, time.Now().Format("2006-01-02 15:04:05"), recipeId)
	if err != nil {
		fmt.Println(err.Error())
	}
}

func deleteRecipe(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["id"]
	if !ok {
		http.Error(w, "Missing ID parameter", http.StatusInternalServerError)
		return
	}

	id, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	stmt, err := db.Prepare("DELETE FROM recipes WHERE id = ?")
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	_, err = stmt.Exec(id)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	json.NewEncoder(w).Encode(recipes)
}

func reorderRecipes(w http.ResponseWriter, r *http.Request) {
	var passedRecipes []Recipe
	json.NewDecoder(r.Body).Decode(&passedRecipes)

	var existingRecipes = getAllRecipes()

	if existingRecipes != nil {
		for passedRecipeIndex, passedRecipe := range passedRecipes {
			for _, existingRecipe := range existingRecipes {
				if passedRecipe.ID == existingRecipe.ID {
					sortOrder := passedRecipeIndex + 1

					_, err := db.Exec("UPDATE recipes SET sortOrder = ? WHERE id = ?", sortOrder, passedRecipe.ID)
					if err != nil {
						fmt.Println("Error updating recipe:", err)
						http.Error(w, err.Error(), http.StatusInternalServerError)
						return
					}
					break
				}
			}
		}
	}

	json.NewEncoder(w).Encode(getAllRecipes())
}

func getAllRecipes() []Recipe {
	rows, err := db.Query("SELECT * FROM recipes")

	if err != nil {
		return nil
	}

	defer rows.Close()

	var recipes []Recipe
	for rows.Next() {
		var recipe Recipe
		recipe.Ingredients = []Ingredient{}
		recipe.Methods = []Method{}

		rows.Scan(
			&recipe.ID,
			&recipe.Name,
			&recipe.Url,
			&recipe.CreatedAt,
			&recipe.LastEditedAt,
			&recipe.Type,
			&recipe.SortOrder,
		)

		recipe.Ingredients = getRecipeIngredients(recipe.ID, "")
		recipe.Methods = getRecipeMethods(recipe.ID)
		recipe.Portion = getRecipePortion(recipe.ID)
		recipe.Image = getRecipeCoverImage(recipe.ID)
		recipe.Dividers = getRecipeDividers(recipe.ID)
		recipe.Equipments = getRecipeEquipments(recipe.ID)

		recipes = append(recipes, recipe)
	}
	return recipes
}

func getRecipePortion(recipeId int) *Portion {
	row := db.QueryRow(`
		SELECT * FROM portions
		WHERE recipe_id = ?
	`, recipeId)

	var portion Portion
	row.Scan(
		&portion.ID,
		&portion.Value,
		&portion.Measurement,
		&portion.RecipeID,
	)

	if portion.ID == 0 {
		return nil
	}

	return &portion
}

func addPortion(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)

	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	var portion Portion
	json.NewDecoder(r.Body).Decode(&portion)

	recipePortion := getRecipePortion(recipeId)

	if recipePortion == nil {
		_, err := db.Exec(`
			INSERT INTO portions(value, measurement, recipe_id) VALUES(?,?,?)
		`, portion.Value, portion.Measurement, recipeId)
		if err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	} else {
		_, err := db.Exec(`
			UPDATE portions SET value = ?, measurement = ? WHERE recipe_id = ?
		`, portion.Value, portion.Measurement, recipeId)
		if err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func deletePortion(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["id"]
	if !ok {
		http.Error(w, "Missing ID parameter", http.StatusInternalServerError)
		return
	}

	id, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	stmt, err := db.Prepare("DELETE FROM portions WHERE id = ?")
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	_, err = stmt.Exec(id)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
}

func getPortions(w http.ResponseWriter, r *http.Request) {
	rows, err := db.Query(`
		SELECT * FROM portions
	`)

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	defer rows.Close()
	var portions []Portion
	for rows.Next() {
		var portion Portion
		rows.Scan(
			&portion.ID,
			&portion.Value,
			&portion.Measurement,
			&portion.RecipeID,
		)

		portions = append(portions, portion)
	}

	json.NewEncoder(w).Encode(portions)
}

func getIngredients(w http.ResponseWriter, r *http.Request) {
	rows, err := db.Query(`
		SELECT * FROM ingredients
	`)

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	defer rows.Close()
	var ingredients []Ingredient
	for rows.Next() {
		var ingredient Ingredient
		rows.Scan(
			&ingredient.ID,
			&ingredient.Name,
			&ingredient.Measurement,
			&ingredient.Value,
			&ingredient.SortOrder,
			&ingredient.RecipeID,
		)

		ingredients = append(ingredients, ingredient)
	}

	json.NewEncoder(w).Encode(ingredients)
}

func getRecipeIngredients(recipeId int, searchString string) []Ingredient {
	var rows *sql.Rows
	var err error

	if searchString == "" {
		rows, err = db.Query(`
		SELECT * FROM ingredients
		WHERE recipe_id = ?
		ORDER BY SortOrder ASC
	`, recipeId)
	} else {
		searchPattern := "%" + searchString + "%"
		rows, err = db.Query(`
		SELECT * FROM ingredients
		WHERE recipe_id = ? AND name LIKE '?'
		ORDER BY SortOrder ASC
		`, recipeId, searchPattern)
	}

	if err != nil {
		return []Ingredient{}
	}

	defer rows.Close()

	var ingredients []Ingredient
	for rows.Next() {
		var ingredient Ingredient
		rows.Scan(
			&ingredient.ID,
			&ingredient.Name,
			&ingredient.Measurement,
			&ingredient.Value,
			&ingredient.SortOrder,
			&ingredient.RecipeID,
		)

		ingredients = append(ingredients, ingredient)
	}

	return ingredients
}

func addIngredients(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)
	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	var existingIngredients = getRecipeIngredients(recipeId, "")
	var passedIngredients []Ingredient
	json.NewDecoder(r.Body).Decode(&passedIngredients)

	for passedIngredientIndex, passedIngredient := range passedIngredients {
		found := false
		for _, existingIngredient := range existingIngredients {
			if passedIngredient.ID == existingIngredient.ID {
				sortOrder := passedIngredientIndex + 1

				_, err := db.Exec("UPDATE ingredients SET name = ?, measurement = ?, value = ?, sortOrder = ? WHERE id = ?", passedIngredient.Name, passedIngredient.Measurement, passedIngredient.Value, sortOrder, passedIngredient.ID)
				if err != nil {
					fmt.Println("Error updating ingredient:", err)
					http.Error(w, err.Error(), http.StatusInternalServerError)
					return
				}
				found = true
				break
			}
		}
		if !found {
			sortOrder := passedIngredientIndex + 1 + len(existingIngredients)
			_, err := db.Exec("INSERT INTO ingredients(name, measurement, value, sortOrder, recipe_id) VALUES(?,?,?,?,?)", passedIngredient.Name, passedIngredient.Measurement, passedIngredient.Value, sortOrder, recipeId)
			if err != nil {
				fmt.Println("Error inserting ingredient:", err)
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
		}
	}

	var deleteIds []string
	for _, existing := range existingIngredients {
		found := false
		for _, passed := range passedIngredients {
			if existing.ID == passed.ID {
				found = true
				break
			}
		}
		if !found {
			deleteIds = append(deleteIds, fmt.Sprintf("%d", existing.ID))
		}
	}

	if len(deleteIds) > 0 {
		query := fmt.Sprintf("DELETE FROM ingredients WHERE id IN (%s)", strings.Join(deleteIds, ", "))

		_, err = db.Exec(query)
		if err != nil {
			fmt.Println("Error executing query:", err)
		}
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func addIngredient(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)
	if recipe.ID == 0 {
		json.NewEncoder(w).Encode(nil)
		return
	}

	var existingIngredients = getRecipeIngredients(recipeId, "")
	var passedIngredient Ingredient
	json.NewDecoder(r.Body).Decode(&passedIngredient)
	found := false
	for existingIngredientIndex, existingIngredient := range existingIngredients {
		if passedIngredient.ID == existingIngredient.ID {
			sortOrder := existingIngredientIndex + 1

			_, err := db.Exec("UPDATE ingredients SET name = ?, measurement = ?, value = ?, sortOrder = ? WHERE id = ?", passedIngredient.Name, passedIngredient.Measurement, passedIngredient.Value, sortOrder, passedIngredient.ID)
			if err != nil {
				fmt.Println("Error updating ingredient:", err)
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
			found = true
			break
		}
	}
	if !found {
		sortOrder := 1 + len(existingIngredients)

		_, err := db.Exec("INSERT INTO ingredients(name, measurement, value, sortOrder, recipe_id) VALUES(?,?,?,?,?)", passedIngredient.Name, passedIngredient.Measurement, passedIngredient.Value, sortOrder, recipeId)
		if err != nil {
			fmt.Println("Error inserting ingredient:", err)
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func deleteIngredient(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["id"]
	if !ok {
		http.Error(w, "Missing ID parameter", http.StatusInternalServerError)
		return
	}

	id, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	// Delete from divider_ingredients
	_, err = db.Exec("DELETE FROM divider_ingredients WHERE ingredient_id = ?", id)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	stmt, err := db.Prepare("DELETE FROM ingredients WHERE id = ?")
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	_, err = stmt.Exec(id)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
}

func getRecipeMethods(recipeId int) []Method {
	rows, err := db.Query(`
		SELECT * FROM methods
		WHERE recipe_id = ?
		ORDER BY SortOrder ASC
	`, recipeId)

	if err != nil {
		return []Method{}
	}

	defer rows.Close()

	var methods []Method
	for rows.Next() {
		var method Method
		rows.Scan(
			&method.ID,
			&method.Value,
			&method.SortOrder,
			&method.RecipeID,
		)

		// Get ingredients for this method
		ingredientRows, err := db.Query(`
			SELECT i.* FROM ingredients i
			JOIN method_ingredients mi ON mi.ingredient_id = i.id
			WHERE mi.method_id = ?
			ORDER BY i.SortOrder ASC
		`, method.ID)

		if err == nil {
			defer ingredientRows.Close()
			var ingredients []Ingredient

			for ingredientRows.Next() {
				var ingredient Ingredient
				ingredientRows.Scan(
					&ingredient.ID,
					&ingredient.Name,
					&ingredient.Measurement,
					&ingredient.Value,
					&ingredient.SortOrder,
					&ingredient.RecipeID,
				)
				ingredients = append(ingredients, ingredient)
			}
			method.Ingredients = ingredients
		}

		methods = append(methods, method)
	}

	return methods
}

func addMethods(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)
	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	var existingMethods = getRecipeMethods(recipeId)

	var passedMethods []Method
	json.NewDecoder(r.Body).Decode(&passedMethods)

	for passedMethodIndex, passedMethod := range passedMethods {
		found := false
		var methodId = passedMethod.ID

		for _, existingMethod := range existingMethods {
			sortOrder := passedMethodIndex + 1

			if passedMethod.ID == existingMethod.ID {
				_, err := db.Exec("UPDATE methods SET value = ?, sortOrder = ? WHERE id = ?", passedMethod.Value, sortOrder, passedMethod.ID)
				if err != nil {
					http.Error(w, err.Error(), http.StatusInternalServerError)
					return
				}
				found = true
				break
			}
		}

		if !found {
			sortOrder := passedMethodIndex + 1 + len(existingMethods)
			result, err := db.Exec("INSERT INTO methods(value, sortOrder, recipe_id) VALUES(?,?,?)", passedMethod.Value, sortOrder, recipeId)
			if err != nil {
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
			lastId, _ := result.LastInsertId()
			methodId = int(lastId)
		}

		// Delete existing method-ingredient relationships
		_, err = db.Exec("DELETE FROM method_ingredients WHERE method_id = ?", methodId)
		if err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}

		// Add new method-ingredient relationships
		if len(passedMethod.Ingredients) > 0 {
			for _, ingredient := range passedMethod.Ingredients {
				_, err = db.Exec("INSERT INTO method_ingredients(method_id, ingredient_id) VALUES(?,?)", methodId, ingredient.ID)
				if err != nil {
					http.Error(w, err.Error(), http.StatusInternalServerError)
					return
				}
			}
		}
	}

	var deleteIds []string
	for _, existing := range existingMethods {
		found := false
		for _, passed := range passedMethods {
			if existing.ID == passed.ID {
				found = true
				break
			}
		}
		if !found {
			deleteIds = append(deleteIds, fmt.Sprintf("%d", existing.ID))
		}
	}

	if len(deleteIds) > 0 {
		query := fmt.Sprintf("DELETE FROM methods WHERE id IN (%s)", strings.Join(deleteIds, ", "))

		_, err = db.Exec(query)
		if err != nil {
			fmt.Println("Error executing query:", err)
		}
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func addMethod(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)
	if recipe.ID == 0 {
		json.NewEncoder(w).Encode(nil)
		return
	}

	var existingMethods = getRecipeMethods(recipeId)

	var passedMethod Method
	json.NewDecoder(r.Body).Decode(&passedMethod)

	found := false
	var methodId int

	for existingMethodIndex, existingMethod := range existingMethods {
		sortOrder := existingMethodIndex + 1

		if passedMethod.ID == existingMethod.ID {
			_, err := db.Exec("UPDATE methods SET value = ?, sortOrder = ? WHERE id = ?", passedMethod.Value, sortOrder, passedMethod.ID)
			if err != nil {
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
			methodId = passedMethod.ID
			found = true
			break
		}
	}

	if !found {
		sortOrder := 1 + len(existingMethods)
		result, err := db.Exec("INSERT INTO methods(value, sortOrder, recipe_id) VALUES(?,?,?)", passedMethod.Value, sortOrder, recipeId)
		if err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
		lastId, _ := result.LastInsertId()
		methodId = int(lastId)
	}

	// Delete existing method-ingredient relationships
	_, err = db.Exec("DELETE FROM method_ingredients WHERE method_id = ?", methodId)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	// Add new method-ingredient relationships
	if len(passedMethod.Ingredients) > 0 {
		for _, ingredient := range passedMethod.Ingredients {
			_, err = db.Exec("INSERT INTO method_ingredients(method_id, ingredient_id) VALUES(?,?)", methodId, ingredient.ID)
			if err != nil {
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
		}
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func deleteMethod(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["id"]
	if !ok {
		http.Error(w, "Missing ID parameter", http.StatusInternalServerError)
		return
	}

	id, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	// Delete from divider_methods
	_, err = db.Exec("DELETE FROM divider_methods WHERE method_id = ?", id)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	stmt, err := db.Prepare("DELETE FROM methods WHERE id = ?")
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	_, err = stmt.Exec(id)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
}

func detectImageExt(filename string) string {
	if filename != "" {
		lowerExt := strings.ToLower(strings.TrimPrefix(filepath.Ext(filename), "."))
		if lowerExt == "jpg" || lowerExt == "jpeg" {
			return "jpg"
		}
	}
	return "png"
}

func updateImage(w http.ResponseWriter, r *http.Request) {
	file, header, err := r.FormFile("image")
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}
	defer file.Close()

	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)

	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	imgBytes, err := io.ReadAll(file)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	filename := ""
	if header != nil {
		filename = header.Filename
	}
	ext := detectImageExt(filename)

	err = saveImage(imgBytes, recipeId, recipe.Image, ext)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func saveImage(data []byte, recipeId int, existingCover *Image, ext string) error {
	url := base64.StdEncoding.EncodeToString(data)
	filename := generateRandomFilename(ext)

	if existingCover != nil {
		_, err := db.Exec("UPDATE images SET url = ?, filename = ? WHERE id = ?",
			url, filename, existingCover.ID,
		)
		return err
	}
	_, err := db.Exec("INSERT INTO images(filename, url, recipe_id, sortOrder) VALUES(?,?,?,0)",
		filename, url, recipeId,
	)
	return err
}

func addRecipeImages(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]
	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusBadRequest)
		return
	}

	recipe := getRecipeById(recipeId)
	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	if err := r.ParseMultipartForm(64 << 20); err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}

	fileHeaders := r.MultipartForm.File["images"]
	if len(fileHeaders) == 0 {
		fileHeaders = r.MultipartForm.File["image"]
	}
	if len(fileHeaders) == 0 {
		http.Error(w, "No image files provided", http.StatusBadRequest)
		return
	}

	var maxSort int
	_ = db.QueryRow("SELECT COALESCE(MAX(sortOrder), -1) FROM images WHERE recipe_id = ?", recipeId).Scan(&maxSort)

	tx, err := db.Begin()
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	for i, fh := range fileHeaders {
		file, err := fh.Open()
		if err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
		imgBytes, readErr := io.ReadAll(file)
		file.Close()
		if readErr != nil {
			tx.Rollback()
			http.Error(w, readErr.Error(), http.StatusInternalServerError)
			return
		}

		ext := detectImageExt(fh.Filename)
		filename := generateRandomFilename(ext)
		url := base64.StdEncoding.EncodeToString(imgBytes)

		if _, err := tx.Exec(
			"INSERT INTO images(filename, url, recipe_id, sortOrder) VALUES(?,?,?,?)",
			filename, url, recipeId, maxSort+1+i,
		); err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	if err := tx.Commit(); err != nil {
		tx.Rollback()
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeId)
	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func replaceImageById(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["id"]
	imageId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid image ID parameter", http.StatusBadRequest)
		return
	}

	var recipeId int
	if err := db.QueryRow("SELECT recipe_id FROM images WHERE id = ?", imageId).Scan(&recipeId); err != nil {
		http.Error(w, "Image not found", http.StatusNotFound)
		return
	}

	file, header, err := r.FormFile("image")
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}
	defer file.Close()

	imgBytes, err := io.ReadAll(file)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	filename := ""
	if header != nil {
		filename = header.Filename
	}
	newFilename := generateRandomFilename(detectImageExt(filename))
	url := base64.StdEncoding.EncodeToString(imgBytes)

	if _, err := db.Exec("UPDATE images SET url = ?, filename = ? WHERE id = ?", url, newFilename, imageId); err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeId)
	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func deleteImage(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["id"]
	imageId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid image ID parameter", http.StatusBadRequest)
		return
	}

	var recipeId int
	if err := db.QueryRow("SELECT recipe_id FROM images WHERE id = ?", imageId).Scan(&recipeId); err != nil {
		http.Error(w, "Image not found", http.StatusNotFound)
		return
	}

	if _, err := db.Exec("DELETE FROM images WHERE id = ?", imageId); err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeId)
	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func setCoverImage(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["id"]
	imageId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid image ID parameter", http.StatusBadRequest)
		return
	}

	var recipeId int
	if err := db.QueryRow("SELECT recipe_id FROM images WHERE id = ?", imageId).Scan(&recipeId); err != nil {
		http.Error(w, "Image not found", http.StatusNotFound)
		return
	}

	existing := getRecipeImages(recipeId)

	tx, err := db.Begin()
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	if _, err := tx.Exec("UPDATE images SET sortOrder = 0 WHERE id = ?", imageId); err != nil {
		tx.Rollback()
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	nextOrder := 1
	for _, img := range existing {
		if img.ID == imageId {
			continue
		}
		if _, err := tx.Exec("UPDATE images SET sortOrder = ? WHERE id = ?", nextOrder, img.ID); err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
		nextOrder++
	}

	if err := tx.Commit(); err != nil {
		tx.Rollback()
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeId)
	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func generateRandomFilename(ext string) string {
	b := make([]byte, 16)
	_, err := rand.Read(b)
	if err != nil {
		panic(err)
	}
	return fmt.Sprintf("%s.%s", hex.EncodeToString(b), ext)
}

func getRecipeCoverImage(recipeId int) *Image {
	row := db.QueryRow(`
		SELECT id, url, filename, recipe_id, COALESCE(sortOrder, 0) FROM images
		WHERE recipe_id = ?
		ORDER BY COALESCE(sortOrder, 0) ASC, id ASC
		LIMIT 1
	`, recipeId)

	var image Image
	row.Scan(
		&image.ID,
		&image.Url,
		&image.Filename,
		&image.RecipeID,
		&image.SortOrder,
	)

	if image.ID == 0 {
		return nil
	}

	return &image
}

func getRecipeImages(recipeId int) []Image {
	rows, err := db.Query(`
		SELECT id, url, filename, recipe_id, COALESCE(sortOrder, 0) FROM images
		WHERE recipe_id = ?
		ORDER BY COALESCE(sortOrder, 0) ASC, id ASC
	`, recipeId)
	if err != nil {
		return []Image{}
	}
	defer rows.Close()

	images := []Image{}
	for rows.Next() {
		var image Image
		if err := rows.Scan(
			&image.ID,
			&image.Url,
			&image.Filename,
			&image.RecipeID,
			&image.SortOrder,
		); err == nil {
			images = append(images, image)
		}
	}
	return images
}

func getImages(w http.ResponseWriter, r *http.Request) {
	rows, err := db.Query(`
		SELECT id, url, filename, recipe_id, COALESCE(sortOrder, 0) FROM images
		ORDER BY recipe_id ASC, COALESCE(sortOrder, 0) ASC, id ASC
	`)

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	defer rows.Close()
	var images []Image
	for rows.Next() {
		var image Image
		rows.Scan(
			&image.ID,
			&image.Url,
			&image.Filename,
			&image.RecipeID,
			&image.SortOrder,
		)

		images = append(images, image)
	}

	json.NewEncoder(w).Encode(images)
}

func getRecipeDividers(recipeId int) []Divider {
	rows, err := db.Query("SELECT * FROM dividers WHERE recipe_id = ?", recipeId)
	if err != nil {
		return []Divider{}
	}
	defer rows.Close()

	var dividers []Divider
	for rows.Next() {
		var divider Divider
		if err := rows.Scan(&divider.ID, &divider.Title, &divider.RecipeID, &divider.SortOrder); err != nil {
			return []Divider{}
		}
		// Populate ingredients for this divider
		ingredientRows, err := db.Query("SELECT i.id, i.name, i.measurement, i.value, i.sortOrder, i.recipe_id FROM ingredients i JOIN divider_ingredients di ON i.id = di.ingredient_id WHERE di.divider_id = ?", divider.ID)
		if err == nil {
			var ingredients []Ingredient
			for ingredientRows.Next() {
				var ingredient Ingredient
				ingredientRows.Scan(
					&ingredient.ID,
					&ingredient.Name,
					&ingredient.Measurement,
					&ingredient.Value,
					&ingredient.SortOrder,
					&ingredient.RecipeID,
				)
				ingredients = append(ingredients, ingredient)
			}
			divider.Ingredients = ingredients
			ingredientRows.Close()
		}
		// Populate methods for this divider
		methodRows, err := db.Query("SELECT m.id, m.value, m.sortOrder, m.recipe_id FROM methods m JOIN divider_methods dm ON m.id = dm.method_id WHERE dm.divider_id = ?", divider.ID)
		if err == nil {
			var methods []Method
			for methodRows.Next() {
				var method Method
				methodRows.Scan(
					&method.ID,
					&method.Value,
					&method.SortOrder,
					&method.RecipeID,
				)
				methods = append(methods, method)
			}
			divider.Methods = methods
			methodRows.Close()
		}
		dividers = append(dividers, divider)
	}
	return dividers
}

func getDividerById(dividerId int) Divider {
	row := db.QueryRow(`
		SELECT * FROM dividers WHERE id = ?
	`, dividerId)

	var divider Divider

	row.Scan(
		&divider.ID,
		&divider.Title,
		&divider.RecipeID,
		&divider.SortOrder,
	)

	return divider
}

func getDividers(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["recipe_id"]
	if !ok {
		http.Error(w, "Missing recipe_id parameter", http.StatusInternalServerError)
		return
	}

	id, _ := strconv.Atoi(idStr)
	dividers := getRecipeDividers(id)
	json.NewEncoder(w).Encode(dividers)
}

func addIngredientsToDivider(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	recipeIDStr := params["recipe_id"]
	dividerIDStr := params["divider_id"]

	recipeID, err := strconv.Atoi(recipeIDStr)
	if err != nil {
		http.Error(w, "Invalid recipe_id parameter", http.StatusBadRequest)
		return
	}
	dividerID, err := strconv.Atoi(dividerIDStr)
	if err != nil {
		http.Error(w, "Invalid divider_id parameter", http.StatusBadRequest)
		return
	}

	var ingredients []Ingredient
	if err := json.NewDecoder(r.Body).Decode(&ingredients); err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}

	for _, ingredient := range ingredients {
		ingredientID := ingredient.ID
		if ingredientID == 0 {
			result, err := db.Exec("INSERT INTO ingredients(name, measurement, value, sortOrder, recipe_id) VALUES(?,?,?,?,?)", ingredient.Name, ingredient.Measurement, ingredient.Value, ingredient.SortOrder, recipeID)
			if err != nil {
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
			lastId, _ := result.LastInsertId()
			ingredientID = int(lastId)
		}

		var exists int
		err := db.QueryRow("SELECT 1 FROM divider_ingredients WHERE ingredient_id = ? AND divider_id = ?", ingredientID, dividerID).Scan(&exists)
		if err == sql.ErrNoRows {
			_, err := db.Exec("INSERT INTO divider_ingredients (ingredient_id, divider_id) VALUES (?, ?)", ingredientID, dividerID)
			if err != nil {
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
		} else if err != nil && err != sql.ErrNoRows {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	w.WriteHeader(http.StatusNoContent)
}

func addMethodsToDivider(w http.ResponseWriter, r *http.Request) {
	var req struct {
		MethodIDs []int `json:"method_ids"`
		DividerID int   `json:"divider_id"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}

	for _, methodID := range req.MethodIDs {
		var exists int
		err := db.QueryRow("SELECT 1 FROM divider_methods WHERE method_id = ? AND divider_id = ?", methodID, req.DividerID).Scan(&exists)
		if err == sql.ErrNoRows {
			_, err := db.Exec("INSERT INTO divider_methods (method_id, divider_id) VALUES (?, ?)", methodID, req.DividerID)
			if err != nil {
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
		} else if err != nil && err != sql.ErrNoRows {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	w.WriteHeader(http.StatusNoContent)
}

func addDividerToRecipe(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid recipe_id parameter", http.StatusInternalServerError)
		return
	}

	recipe := getRecipeById(recipeId)

	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	var existingDividers = getRecipeDividers(recipeId)
	var passedDivider Divider
	json.NewDecoder(r.Body).Decode(&passedDivider)
	found := false
	dividerId := 0
	for existingDividerIndex, existingDivider := range existingDividers {
		if passedDivider.ID == existingDivider.ID {
			sortOrder := existingDividerIndex + 1

			_, err := db.Exec("UPDATE dividers SET title = ?, sortOrder = ?, recipe_id = ? WHERE id = ?", passedDivider.Title, sortOrder, recipeId, passedDivider.ID)
			if err != nil {
				fmt.Println("Error updating divider:", err)
				http.Error(w, err.Error(), http.StatusInternalServerError)
				return
			}
			dividerId = passedDivider.ID
			found = true
			break
		}
	}
	if !found {
		sortOrder := 1 + len(existingDividers)

		result, err := db.Exec("INSERT INTO dividers(title, sortOrder, recipe_id) VALUES(?,?,?)", passedDivider.Title, sortOrder, recipeId)
		if err != nil {
			fmt.Println("Error inserting divider:", err)
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}

		lastId, _ := result.LastInsertId()
		dividerId = int(lastId)
	}

	updateRecipeLastEdited(recipeId)

	json.NewEncoder(w).Encode(getDividerById(dividerId))
}

func deleteDividers(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr, ok := params["recipe_id"]
	if !ok {
		http.Error(w, "Missing recipe_id parameter", http.StatusInternalServerError)
		return
	}

	recipeID, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid recipe_id parameter", http.StatusInternalServerError)
		return
	}

	dividers := getRecipeDividers(recipeID)
	if len(dividers) == 0 {
		// Nothing to delete
		w.WriteHeader(http.StatusNoContent)
		return
	}

	tx, err := db.Begin()
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	// Iterate through all dividers for the recipe and remove associations and the divider rows
	for _, divider := range dividers {
		// Reassign any ingredients associated with this divider back to the recipe (safe no-op if already set)
		rows, err := tx.Query("SELECT ingredient_id FROM divider_ingredients WHERE divider_id = ?", divider.ID)
		if err == nil {
			var ingredientID int
			for rows.Next() {
				if err := rows.Scan(&ingredientID); err == nil {
					_, _ = tx.Exec("UPDATE ingredients SET recipe_id = ? WHERE id = ?", recipeID, ingredientID)
				}
			}
			rows.Close()
		}

		if _, err := tx.Exec("DELETE FROM divider_ingredients WHERE divider_id = ?", divider.ID); err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}

		if _, err := tx.Exec("DELETE FROM divider_methods WHERE divider_id = ?", divider.ID); err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}

		if _, err := tx.Exec("DELETE FROM dividers WHERE id = ?", divider.ID); err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	if err := tx.Commit(); err != nil {
		tx.Rollback()
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeID)

	w.WriteHeader(http.StatusNoContent)
}

func getRecipeEquipments(recipeId int) []Equipment {
	rows, err := db.Query(`
		SELECT id, name, sortOrder, recipe_id FROM equipments
		WHERE recipe_id = ?
		ORDER BY sortOrder ASC
	`, recipeId)
	if err != nil {
		return []Equipment{}
	}
	defer rows.Close()

	equipments := []Equipment{}
	for rows.Next() {
		var eq Equipment
		if err := rows.Scan(&eq.ID, &eq.Name, &eq.SortOrder, &eq.RecipeID); err == nil {
			equipments = append(equipments, eq)
		}
	}
	return equipments
}

func addEquipments(w http.ResponseWriter, r *http.Request) {
	params := mux.Vars(r)
	idStr := params["recipe_id"]

	recipeId, err := strconv.Atoi(idStr)
	if err != nil {
		http.Error(w, "Invalid ID parameter", http.StatusBadRequest)
		return
	}

	recipe := getRecipeById(recipeId)
	if recipe.ID == 0 {
		http.Error(w, "Recipe not found", http.StatusNotFound)
		return
	}

	var passedEquipments []Equipment
	if err := json.NewDecoder(r.Body).Decode(&passedEquipments); err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}

	tx, err := db.Begin()
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	if _, err := tx.Exec("DELETE FROM equipments WHERE recipe_id = ?", recipeId); err != nil {
		tx.Rollback()
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	for idx, eq := range passedEquipments {
		trimmedName := strings.TrimSpace(eq.Name)
		if trimmedName == "" {
			continue
		}
		if _, err := tx.Exec(
			"INSERT INTO equipments(name, sortOrder, recipe_id) VALUES(?,?,?)",
			trimmedName, idx+1, recipeId,
		); err != nil {
			tx.Rollback()
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
	}

	if err := tx.Commit(); err != nil {
		tx.Rollback()
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	updateRecipeLastEdited(recipeId)
	json.NewEncoder(w).Encode(getRecipeById(recipeId))
}

func ensureTables() error {
	_, err := db.Exec(`
		CREATE TABLE IF NOT EXISTS equipments (
			id INTEGER PRIMARY KEY AUTOINCREMENT,
			name TEXT,
			sortOrder INTEGER,
			recipe_id INTEGER,
			FOREIGN KEY (recipe_id) REFERENCES recipes(id) ON DELETE CASCADE ON UPDATE NO ACTION
		)
	`)
	if err != nil {
		return err
	}

	// Safely add sortOrder column to images table if upgrading an existing database
	rows, err := db.Query("PRAGMA table_info(images)")
	if err == nil {
		hasSortOrder := false
		for rows.Next() {
			var cid int
			var name, colType string
			var notNull, pk int
			var dflt sql.NullString
			if scanErr := rows.Scan(&cid, &name, &colType, &notNull, &dflt, &pk); scanErr == nil {
				if name == "sortOrder" {
					hasSortOrder = true
					break
				}
			}
		}
		rows.Close()
		if !hasSortOrder {
			if _, alterErr := db.Exec("ALTER TABLE images ADD COLUMN sortOrder INTEGER DEFAULT 0"); alterErr != nil {
				return alterErr
			}
		}
	}

	return nil
}

func setupRouter() *mux.Router {
	router := mux.NewRouter().StrictSlash(true)
	// Recipe routes
	router.HandleFunc("/recipes", getRecipes).Methods("GET")
	router.HandleFunc("/recipe/{id}", getRecipe).Methods("GET")
	router.HandleFunc("/recipe", createRecipe).Methods("POST")
	router.HandleFunc("/recipe/{id}", updateRecipe).Methods("PUT")
	router.HandleFunc("/recipe/{id}", deleteRecipe).Methods("DELETE")
	router.HandleFunc("/recipes", reorderRecipes).Methods("PUT")

	// Portion routes
	router.HandleFunc("/portion/{recipe_id}", addPortion).Methods("POST")
	router.HandleFunc("/portion/{id}", deletePortion).Methods("DELETE")
	router.HandleFunc("/portions", getPortions).Methods("GET")

	// Ingredient routes
	router.HandleFunc("/ingredients/{recipe_id}", addIngredients).Methods("POST")
	router.HandleFunc("/ingredient/{recipe_id}", addIngredient).Methods("POST")
	router.HandleFunc("/ingredient/{id}", deleteIngredient).Methods("DELETE")
	router.HandleFunc("/ingredients", getIngredients).Methods("GET")

	// Method routes
	router.HandleFunc("/methods/{recipe_id}", addMethods).Methods("POST")
	router.HandleFunc("/method/{recipe_id}", addMethod).Methods("POST")
	router.HandleFunc("/method/{id}", deleteMethod).Methods("DELETE")

	// Image routes
	router.HandleFunc("/image/{recipe_id}", updateImage).Methods("POST")
	router.HandleFunc("/images/{recipe_id}", addRecipeImages).Methods("POST")
	router.HandleFunc("/image/{id}", replaceImageById).Methods("PUT")
	router.HandleFunc("/image/{id}", deleteImage).Methods("DELETE")
	router.HandleFunc("/image/{id}/cover", setCoverImage).Methods("PUT")
	router.HandleFunc("/images", getImages).Methods("GET")

	// Divider routes
	router.HandleFunc("/dividers/{recipe_id}", getDividers).Methods("GET")
	router.HandleFunc("/divider/{recipe_id}", addDividerToRecipe).Methods("POST")
	router.HandleFunc("/divider/{recipe_id}/{divider_id}/ingredients", addIngredientsToDivider).Methods("POST")
	router.HandleFunc("/divider/methods", addMethodsToDivider).Methods("POST")
	router.HandleFunc("/dividers/{recipe_id}", deleteDividers).Methods("DELETE")

	// Equipment routes
	router.HandleFunc("/equipment/{recipe_id}", addEquipments).Methods("POST")

	return router
}

func main() {
	var err error
	db, err = sql.Open("sqlite3", "./database/database.db")
	if err != nil {
		log.Fatal(err)
	}
	defer db.Close()

	if err := ensureTables(); err != nil {
		log.Fatal(err)
	}

	router := setupRouter()

	fmt.Println("Starting server on :1009...")
	http.ListenAndServe(":1009", router)
}

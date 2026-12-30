package main

import (
	"bytes"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"testing"

	_ "github.com/mattn/go-sqlite3"
)

func setupTestDB(t *testing.T) func() {
	t.Helper()
	var err error
	db, err = sql.Open("sqlite3", ":memory:")
	if err != nil {
		t.Fatalf("failed to open in-memory sqlite: %v", err)
	}

	schema := `
	CREATE TABLE recipes (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		name TEXT,
		url TEXT,
		createdAt TEXT,
		lastEditedAt TEXT,
		type TEXT,
		sortOrder INTEGER
	);
	CREATE TABLE portions (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		value DOUBLE,
		measurement TEXT,
		recipe_id INTEGER,
		FOREIGN KEY (recipe_id) REFERENCES recipes(id) ON DELETE CASCADE ON UPDATE NO ACTION
	);
	CREATE TABLE ingredients (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		name TEXT,
		measurement TEXT,
		value DOUBLE,
		sortOrder INTEGER,
		recipe_id INTEGER,
		FOREIGN KEY (recipe_id) REFERENCES recipes(id) ON DELETE CASCADE ON UPDATE NO ACTION
	);
	CREATE TABLE methods (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		value TEXT,
		sortOrder INTEGER,
		recipe_id INTEGER,
		FOREIGN KEY (recipe_id) REFERENCES recipes(id) ON DELETE CASCADE ON UPDATE NO ACTION
	);
	CREATE TABLE images (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		url string,
		filename TEXT,
		recipe_id INTEGER,
		FOREIGN KEY (recipe_id) REFERENCES recipes(id) ON DELETE CASCADE ON UPDATE NO ACTION
	);
	CREATE TABLE method_ingredients (
		method_id INTEGER NOT NULL,
		ingredient_id INTEGER NOT NULL,
		FOREIGN KEY (method_id) REFERENCES methods(id) ON DELETE CASCADE,
		FOREIGN KEY (ingredient_id) REFERENCES ingredients(id) ON DELETE CASCADE,
		PRIMARY KEY (method_id, ingredient_id)
	);
	CREATE TABLE dividers (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		title TEXT,
		recipe_id INTEGER NOT NULL,
		sortOrder INTEGER,
		FOREIGN KEY (recipe_id) REFERENCES recipes(id) ON DELETE CASCADE
	);
	CREATE TABLE divider_ingredients (
		ingredient_id INTEGER NOT NULL,
		divider_id INTEGER NOT NULL,
		FOREIGN KEY (divider_id) REFERENCES dividers(id) ON DELETE CASCADE ON UPDATE NO ACTION,
		FOREIGN KEY (ingredient_id) REFERENCES ingredients(id) ON DELETE CASCADE ON UPDATE NO ACTION,
		PRIMARY KEY (ingredient_id, divider_id)
	);
	CREATE TABLE divider_methods (
		method_id INTEGER NOT NULL,
		divider_id INTEGER NOT NULL,
		PRIMARY KEY (method_id, divider_id),
		FOREIGN KEY (divider_id) REFERENCES dividers(id) ON DELETE CASCADE ON UPDATE NO ACTION,
		FOREIGN KEY (method_id) REFERENCES methods(id) ON DELETE CASCADE ON UPDATE NO ACTION
	);
	`
	if _, err := db.Exec(schema); err != nil {
		t.Fatalf("failed to initialize schema: %v", err)
	}
	if err := ensureTables(); err != nil {
		t.Fatalf("ensureTables failed: %v", err)
	}
	return func() {
		_ = db.Close()
	}
}

func createTestRecipe(t *testing.T, router http.Handler, name string) Recipe {
	t.Helper()
	body := fmt.Sprintf(`{"name":%q,"type":"dinner","url":"https://example.com"}`, name)
	req := httptest.NewRequest(http.MethodPost, "/recipe", bytes.NewBufferString(body))
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200 creating recipe, got %d: %s", rec.Code, rec.Body.String())
	}
	var recipe Recipe
	if err := json.Unmarshal(rec.Body.Bytes(), &recipe); err != nil {
		t.Fatalf("failed to decode created recipe: %v", err)
	}
	return recipe
}

func uploadImageRequest(t *testing.T, url string, filename string, data []byte) *http.Request {
	t.Helper()
	var buf bytes.Buffer
	writer := multipart.NewWriter(&buf)
	part, err := writer.CreateFormFile("image", filename)
	if err != nil {
		t.Fatalf("failed to create form file: %v", err)
	}
	if _, err := part.Write(data); err != nil {
		t.Fatalf("failed to write image bytes: %v", err)
	}
	if err := writer.Close(); err != nil {
		t.Fatalf("failed to close multipart writer: %v", err)
	}
	req := httptest.NewRequest(http.MethodPost, url, &buf)
	req.Header.Set("Content-Type", writer.FormDataContentType())
	return req
}

func TestImageUploadAndReplace(t *testing.T) {
	cleanup := setupTestDB(t)
	defer cleanup()

	router := setupRouter()
	recipe := createTestRecipe(t, router, "Photo Recipe")

	firstBytes := []byte{0xFF, 0xD8, 0xFF, 0xE0, 0x01, 0x02, 0x03}
	req := uploadImageRequest(t, fmt.Sprintf("/image/%d", recipe.ID), "recipe-1.jpg", firstBytes)
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200 uploading image, got %d: %s", rec.Code, rec.Body.String())
	}

	var updated Recipe
	if err := json.Unmarshal(rec.Body.Bytes(), &updated); err != nil {
		t.Fatalf("failed to decode updated recipe: %v", err)
	}
	if updated.Image == nil {
		t.Fatalf("expected uploaded image on recipe")
	}
	decoded, err := base64.StdEncoding.DecodeString(updated.Image.Url)
	if err != nil {
		t.Fatalf("invalid base64 image url: %v", err)
	}
	if !bytes.Equal(decoded, firstBytes) {
		t.Fatalf("uploaded image bytes mismatch")
	}

	// Replace image
	secondBytes := []byte{0xFF, 0xD8, 0xFF, 0xE1, 0x09, 0x08, 0x07, 0x06}
	req2 := uploadImageRequest(t, fmt.Sprintf("/image/%d", recipe.ID), "recipe-1.jpeg", secondBytes)
	rec2 := httptest.NewRecorder()
	router.ServeHTTP(rec2, req2)
	if rec2.Code != http.StatusOK {
		t.Fatalf("expected 200 replacing image, got %d: %s", rec2.Code, rec2.Body.String())
	}

	getReq := httptest.NewRequest(http.MethodGet, fmt.Sprintf("/recipe/%d", recipe.ID), nil)
	getRec := httptest.NewRecorder()
	router.ServeHTTP(getRec, getReq)
	var fetched Recipe
	if err := json.Unmarshal(getRec.Body.Bytes(), &fetched); err != nil {
		t.Fatalf("failed to decode fetched recipe: %v", err)
	}
	decoded2, err := base64.StdEncoding.DecodeString(fetched.Image.Url)
	if err != nil {
		t.Fatalf("invalid replaced base64 image: %v", err)
	}
	if !bytes.Equal(decoded2, secondBytes) {
		t.Fatalf("replaced image bytes mismatch")
	}

	// Invalid recipe ID returns 404
	badReq := uploadImageRequest(t, "/image/9999", "missing.jpg", firstBytes)
	badRec := httptest.NewRecorder()
	router.ServeHTTP(badRec, badReq)
	if badRec.Code != http.StatusNotFound {
		t.Fatalf("expected 404 for missing recipe image upload, got %d", badRec.Code)
	}
}

func TestEquipmentCRUD(t *testing.T) {
	cleanup := setupTestDB(t)
	defer cleanup()

	router := setupRouter()
	recipe := createTestRecipe(t, router, "Equipment Recipe")

	// Create
	req := httptest.NewRequest(http.MethodPost, fmt.Sprintf("/equipment/%d", recipe.ID),
		bytes.NewBufferString(`[{"name":"Mixing bowl"},{"name":"Whisk"}]`))
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200 adding equipment, got %d: %s", rec.Code, rec.Body.String())
	}

	var r1 Recipe
	if err := json.Unmarshal(rec.Body.Bytes(), &r1); err != nil {
		t.Fatalf("decode failed: %v", err)
	}
	if len(r1.Equipments) != 2 || r1.Equipments[0].Name != "Mixing bowl" || r1.Equipments[1].Name != "Whisk" {
		t.Fatalf("unexpected equipments: %+v", r1.Equipments)
	}

	// Update
	req2 := httptest.NewRequest(http.MethodPost, fmt.Sprintf("/equipment/%d", recipe.ID),
		bytes.NewBufferString(`[{"name":"Baking dish"}]`))
	rec2 := httptest.NewRecorder()
	router.ServeHTTP(rec2, req2)
	if rec2.Code != http.StatusOK {
		t.Fatalf("expected 200 updating equipment, got %d: %s", rec2.Code, rec2.Body.String())
	}
	var r2 Recipe
	if err := json.Unmarshal(rec2.Body.Bytes(), &r2); err != nil {
		t.Fatalf("decode failed: %v", err)
	}
	if len(r2.Equipments) != 1 || r2.Equipments[0].Name != "Baking dish" {
		t.Fatalf("unexpected updated equipments: %+v", r2.Equipments)
	}

	// Clear
	req3 := httptest.NewRequest(http.MethodPost, fmt.Sprintf("/equipment/%d", recipe.ID),
		bytes.NewBufferString(`[]`))
	rec3 := httptest.NewRecorder()
	router.ServeHTTP(rec3, req3)
	if rec3.Code != http.StatusOK {
		t.Fatalf("expected 200 clearing equipment, got %d: %s", rec3.Code, rec3.Body.String())
	}
	var r3 Recipe
	if err := json.Unmarshal(rec3.Body.Bytes(), &r3); err != nil {
		t.Fatalf("decode failed: %v", err)
	}
	if len(r3.Equipments) != 0 {
		t.Fatalf("expected empty equipments after clear, got: %+v", r3.Equipments)
	}

	// 404 for unknown recipe
	badReq := httptest.NewRequest(http.MethodPost, "/equipment/9999",
		bytes.NewBufferString(`[{"name":"Pan"}]`))
	badRec := httptest.NewRecorder()
	router.ServeHTTP(badRec, badReq)
	if badRec.Code != http.StatusNotFound {
		t.Fatalf("expected 404 for missing recipe equipment, got %d", badRec.Code)
	}
}

func TestDividerIngredientsAssociation(t *testing.T) {
	cleanup := setupTestDB(t)
	defer cleanup()

	router := setupRouter()
	recipe := createTestRecipe(t, router, "Pie Recipe")

	// Create divider
	divReq := httptest.NewRequest(http.MethodPost, fmt.Sprintf("/divider/%d", recipe.ID),
		bytes.NewBufferString(`{"title":"For the crust"}`))
	divRec := httptest.NewRecorder()
	router.ServeHTTP(divRec, divReq)
	if divRec.Code != http.StatusOK {
		t.Fatalf("expected 200 creating divider, got %d: %s", divRec.Code, divRec.Body.String())
	}
	var divider Divider
	if err := json.Unmarshal(divRec.Body.Bytes(), &divider); err != nil {
		t.Fatalf("decode divider failed: %v", err)
	}
	if divider.ID == 0 {
		t.Fatalf("expected non-zero divider ID")
	}

	// Attach ingredients using returned divider.ID
	ingReq := httptest.NewRequest(http.MethodPost, fmt.Sprintf("/divider/%d/%d/ingredients", recipe.ID, divider.ID),
		bytes.NewBufferString(`[{"name":"Flour","value":200,"measurement":"g"},{"name":"Butter","value":100,"measurement":"g"}]`))
	ingRec := httptest.NewRecorder()
	router.ServeHTTP(ingRec, ingReq)
	if ingRec.Code != http.StatusNoContent {
		t.Fatalf("expected 204 adding divider ingredients, got %d: %s", ingRec.Code, ingRec.Body.String())
	}

	getReq := httptest.NewRequest(http.MethodGet, fmt.Sprintf("/recipe/%d", recipe.ID), nil)
	getRec := httptest.NewRecorder()
	router.ServeHTTP(getRec, getReq)
	var fetched Recipe
	if err := json.Unmarshal(getRec.Body.Bytes(), &fetched); err != nil {
		t.Fatalf("decode recipe failed: %v", err)
	}
	if len(fetched.Dividers) != 1 {
		t.Fatalf("expected 1 divider, got %d", len(fetched.Dividers))
	}
	if len(fetched.Dividers[0].Ingredients) != 2 {
		t.Fatalf("expected 2 divider ingredients, got %+v", fetched.Dividers[0].Ingredients)
	}
}

func TestMultiImageGalleryFlow(t *testing.T) {
	cleanup := setupTestDB(t)
	defer cleanup()

	router := setupRouter()
	recipe := createTestRecipe(t, router, "Multi Photo Recipe")

	img1 := []byte{0xFF, 0xD8, 0xFF, 0x01}
	img2 := []byte{0xFF, 0xD8, 0xFF, 0x02}
	img3 := []byte{0xFF, 0xD8, 0xFF, 0x03}

	var buf bytes.Buffer
	writer := multipart.NewWriter(&buf)
	for i, data := range [][]byte{img1, img2, img3} {
		part, err := writer.CreateFormFile("images", fmt.Sprintf("page-%d.jpg", i+1))
		if err != nil {
			t.Fatalf("failed creating multipart file: %v", err)
		}
		if _, err := part.Write(data); err != nil {
			t.Fatalf("failed writing bytes: %v", err)
		}
	}
	writer.Close()

	req := httptest.NewRequest(http.MethodPost, fmt.Sprintf("/images/%d", recipe.ID), &buf)
	req.Header.Set("Content-Type", writer.FormDataContentType())
	rec := httptest.NewRecorder()
	router.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200 uploading multiple images, got %d: %s", rec.Code, rec.Body.String())
	}

	var detail Recipe
	if err := json.Unmarshal(rec.Body.Bytes(), &detail); err != nil {
		t.Fatalf("decode failed: %v", err)
	}
	if len(detail.Images) != 3 {
		t.Fatalf("expected 3 images, got %d", len(detail.Images))
	}
	if detail.Image == nil || detail.Image.ID != detail.Images[0].ID {
		t.Fatalf("expected first image to be cover")
	}

	// GET /recipes returns only cover image (fast list)
	listReq := httptest.NewRequest(http.MethodGet, "/recipes", nil)
	listRec := httptest.NewRecorder()
	router.ServeHTTP(listRec, listReq)
	var recipesList []Recipe
	if err := json.Unmarshal(listRec.Body.Bytes(), &recipesList); err != nil {
		t.Fatalf("decode list failed: %v", err)
	}
	if len(recipesList) != 1 || recipesList[0].Image == nil || len(recipesList[0].Images) != 0 {
		t.Fatalf("expected list endpoint to return only cover image, got %+v", recipesList)
	}

	// Promote image #2 to cover
	secondID := detail.Images[1].ID
	coverReq := httptest.NewRequest(http.MethodPut, fmt.Sprintf("/image/%d/cover", secondID), nil)
	coverRec := httptest.NewRecorder()
	router.ServeHTTP(coverRec, coverReq)
	if coverRec.Code != http.StatusOK {
		t.Fatalf("expected 200 setting cover image, got %d: %s", coverRec.Code, coverRec.Body.String())
	}
	var afterCover Recipe
	_ = json.Unmarshal(coverRec.Body.Bytes(), &afterCover)
	if afterCover.Image == nil || afterCover.Image.ID != secondID || afterCover.Images[0].ID != secondID {
		t.Fatalf("expected image %d as new cover", secondID)
	}

	// Replace image #2 bytes in-place (rotate)
	rotatedBytes := []byte{0xFF, 0xD8, 0xFF, 0x99}
	repReq := uploadImageRequest(t, fmt.Sprintf("/image/%d", secondID), "rotated.jpg", rotatedBytes)
	repReq.Method = http.MethodPut
	repRec := httptest.NewRecorder()
	router.ServeHTTP(repRec, repReq)
	if repRec.Code != http.StatusOK {
		t.Fatalf("expected 200 replacing image by id, got %d: %s", repRec.Code, repRec.Body.String())
	}

	// Delete cover image -> next image becomes cover
	delReq := httptest.NewRequest(http.MethodDelete, fmt.Sprintf("/image/%d", secondID), nil)
	delRec := httptest.NewRecorder()
	router.ServeHTTP(delRec, delReq)
	if delRec.Code != http.StatusOK {
		t.Fatalf("expected 200 deleting image, got %d: %s", delRec.Code, delRec.Body.String())
	}
	var afterDel Recipe
	_ = json.Unmarshal(delRec.Body.Bytes(), &afterDel)
	if len(afterDel.Images) != 2 || afterDel.Image == nil || afterDel.Image.ID != afterDel.Images[0].ID {
		t.Fatalf("expected 2 remaining images with updated cover, got %+v", afterDel)
	}
}

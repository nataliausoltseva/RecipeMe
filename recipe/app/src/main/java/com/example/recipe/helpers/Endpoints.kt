package com.example.recipe.helpers

import com.example.recipe.BuildConfig
import com.example.recipe.data.Divider
import com.example.recipe.data.Equipment
import com.example.recipe.data.Ingredient
import com.example.recipe.data.Method
import com.example.recipe.data.Portion
import com.example.recipe.data.Recipe
import okhttp3.MultipartBody

class Endpoints {
    private var apiInterface: ApiInterface = RetrofitInstance.getInstance().create(ApiInterface::class.java)

    private fun networkErrorMessage(operation: String, e: Exception): String {
        return "$operation failed (server: ${BuildConfig.API_BASE}): ${e.message ?: "network error"}"
    }

    private fun httpErrorMessage(operation: String, code: Int, message: String): String {
        return "$operation failed (HTTP $code): ${message.ifBlank { "server error" }}"
    }

    suspend fun getRecipe(recipeId: Int): Result<Recipe> {
        return try {
            val response = apiInterface.getRecipe(recipeId)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Result.success(body)
            } else {
                Result.failure(Exception(httpErrorMessage("Load recipe", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Load recipe", e)))
        }
    }

    suspend fun getRecipes(search: String?, selectedIngredients: String = "", sortKey: String = "", sortDirection: String = ""): List<Recipe>? {
        return try {
            val response = apiInterface.getRecipes(search, selectedIngredients, sortKey, sortDirection)
            if (response.isSuccessful) {
                response.body()
            } else {
                println("Response error getRecipes: ${response.code()} ${response.message()}")
                null
            }
        } catch (e: Exception) {
            println("Exception error getRecipes: ${e.message}")
            null
        }
    }

    suspend fun updateOrCreateRecipe(recipe: RecipeRequest): Result<Recipe> {
        val op = if (recipe.id == 0) "Create recipe" else "Update recipe"
        return try {
            val response = if (recipe.id == 0) {
                apiInterface.createRecipe(recipe)
            } else {
                apiInterface.updateRecipe(recipe.id, recipe)
            }
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Result.success(body)
            } else {
                Result.failure(Exception(httpErrorMessage(op, response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage(op, e)))
        }
    }

    suspend fun updateOrCreatePortion(portion: Portion, recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.addOrUpdatePortion(recipeId, portion)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Save portion", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Save portion", e)))
        }
    }

    suspend fun addOrUpdateIngredients(ingredients: List<Ingredient>, recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.addOrUpdateIngredients(recipeId, ingredients)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Save ingredients", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Save ingredients", e)))
        }
    }

    suspend fun addOrUpdateMethods(methods: List<Method>, recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.addOrUpdateMethods(recipeId, methods)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Save methods", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Save methods", e)))
        }
    }

    suspend fun addImage(body: MultipartBody.Part, recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.uploadImage(recipeId, body)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Upload image", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Upload image", e)))
        }
    }

    suspend fun addImages(parts: List<MultipartBody.Part>, recipeId: Int): Result<Recipe> {
        return try {
            val response = apiInterface.uploadImages(recipeId, parts)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Result.success(body)
            } else {
                Result.failure(Exception(httpErrorMessage("Upload images", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Upload images", e)))
        }
    }

    suspend fun replaceImage(imageId: Int, part: MultipartBody.Part): Result<Recipe> {
        return try {
            val response = apiInterface.replaceImage(imageId, part)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Result.success(body)
            } else {
                Result.failure(Exception(httpErrorMessage("Replace image", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Replace image", e)))
        }
    }

    suspend fun deleteImage(imageId: Int): Result<Recipe> {
        return try {
            val response = apiInterface.deleteImage(imageId)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Result.success(body)
            } else {
                Result.failure(Exception(httpErrorMessage("Delete image", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Delete image", e)))
        }
    }

    suspend fun setCoverImage(imageId: Int): Result<Recipe> {
        return try {
            val response = apiInterface.setCoverImage(imageId)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Result.success(body)
            } else {
                Result.failure(Exception(httpErrorMessage("Set cover image", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Set cover image", e)))
        }
    }

    suspend fun addOrUpdateEquipment(equipments: List<Equipment>, recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.addOrUpdateEquipment(recipeId, equipments)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Save equipment", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Save equipment", e)))
        }
    }

    suspend fun getIngredients(): List<Ingredient>? {
        return try {
            val response = apiInterface.getIngredients()
            if (response.isSuccessful) {
                response.body()
            } else {
                println("Response error getIngredients: ${response.code()} ${response.message()}")
                null
            }
        } catch (e: Exception) {
            println("Exception error getIngredients: ${e.message}")
            null
        }
    }

    suspend fun reorderRecipes(recipes: List<Recipe>): List<Recipe>? {
        return try {
            val response = apiInterface.reorderRecipes(recipes)
            if (response.isSuccessful) {
                response.body()
            } else {
                println("Response error reorderRecipes: ${response.code()} ${response.message()}")
                null
            }
        } catch (e: Exception) {
            println("Exception error reorderRecipes: ${e.message}")
            null
        }
    }

    suspend fun deleteRecipe(recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.deleteRecipe(recipeId)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Delete recipe", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Delete recipe", e)))
        }
    }

    suspend fun addDivider(recipeId: Int, body: Divider): Result<Divider> {
        return try {
            val response = apiInterface.addDivider(recipeId, body)
            val data = response.body()
            if (response.isSuccessful && data != null) {
                Result.success(data)
            } else {
                Result.failure(Exception(httpErrorMessage("Save section", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Save section", e)))
        }
    }

    suspend fun addIngredientsToDivider(recipeId: Int, dividerId: Int, body: List<Ingredient>): Result<Unit> {
        return try {
            val response = apiInterface.addIngredientsToDivider(recipeId, dividerId, body)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Save section ingredients", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Save section ingredients", e)))
        }
    }

    suspend fun deleteDividers(recipeId: Int): Result<Unit> {
        return try {
            val response = apiInterface.deleteDividers(recipeId)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(httpErrorMessage("Clear sections", response.code(), response.message())))
            }
        } catch (e: Exception) {
            Result.failure(Exception(networkErrorMessage("Clear sections", e)))
        }
    }
}

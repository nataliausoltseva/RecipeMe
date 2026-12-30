package com.example.recipe.data

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.recipe.helpers.Endpoints
import com.example.recipe.helpers.PromptPreferences
import com.example.recipe.helpers.RecipeParseOutcome
import com.example.recipe.helpers.RecipeParser
import com.example.recipe.helpers.RecipePromptConfig
import com.example.recipe.helpers.RecipeRequest
import com.example.recipe.helpers.compressBitmapForUpload
import com.example.recipe.helpers.decodeByteArraySafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

data class ImportPhotoItem(
    val id: String,
    val bitmap: Bitmap,
    val includeInOcr: Boolean = true,
    val attachToRecipe: Boolean = true
)

class RecipeViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(State())
    val uiState: StateFlow<State> = _uiState.asStateFlow()

    private val _selectedRecipeDetail = MutableStateFlow<Recipe?>(null)
    val selectedRecipeDetail: StateFlow<Recipe?> = _selectedRecipeDetail.asStateFlow()

    private val _plainTextInput = MutableStateFlow("")
    val plainTextInput: StateFlow<String> = _plainTextInput.asStateFlow()

    private val _parsedRecipe = MutableStateFlow<RecipeParserInput?>(null)
    val parsedRecipe: StateFlow<RecipeParserInput?> = _parsedRecipe.asStateFlow()

    private val _jsonOutput = MutableStateFlow<String?>(null)
    val jsonOutput: StateFlow<String?> = _jsonOutput.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isLoadingImport = MutableStateFlow(false)
    val isLoadingImport: StateFlow<Boolean> = _isLoadingImport.asStateFlow()

    private val _importStatusMessage = MutableStateFlow<String?>(null)
    val importStatusMessage: StateFlow<String?> = _importStatusMessage.asStateFlow()

    private val _importSuccessMessage = MutableStateFlow<String?>(null)
    val importSuccessMessage: StateFlow<String?> = _importSuccessMessage.asStateFlow()

    private val _extractedOcrText = MutableStateFlow<String?>(null)
    val extractedOcrText: StateFlow<String?> = _extractedOcrText.asStateFlow()

    private val _extractedOcrBitmaps = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val extractedOcrBitmaps: StateFlow<Map<String, Bitmap>> = _extractedOcrBitmaps.asStateFlow()

    private val _promptConfig = MutableStateFlow(RecipePromptConfig())
    val promptConfig: StateFlow<RecipePromptConfig> = _promptConfig.asStateFlow()

    private var promptConfigLoaded = false

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
        coerceInputValues = true
    }

    fun loadRecipeDetail(recipeId: Int) {
        if (recipeId <= 0) {
            _selectedRecipeDetail.value = null
            return
        }
        val cached = _uiState.value.recipes.find { it.id == recipeId }
        if (_selectedRecipeDetail.value?.id != recipeId) {
            _selectedRecipeDetail.value = cached
        }
        viewModelScope.launch(Dispatchers.IO) {
            val endpoints = Endpoints()
            endpoints.getRecipe(recipeId).onSuccess { detail ->
                _selectedRecipeDetail.value = detail
            }
        }
    }

    fun loadPromptConfig(context: Context) {
        if (!promptConfigLoaded) {
            promptConfigLoaded = true
            _promptConfig.value = PromptPreferences.load(context.applicationContext)
        }
    }

    fun updatePromptConfig(context: Context, config: RecipePromptConfig) {
        _promptConfig.value = config
        promptConfigLoaded = true
        PromptPreferences.save(context.applicationContext, config)
    }

    fun resetPromptConfig(context: Context) {
        updatePromptConfig(context, RecipePromptConfig())
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    fun consumeImportSuccessMessage() {
        _importSuccessMessage.value = null
    }

    fun consumeExtractedOcrText() {
        _extractedOcrText.value = null
        _extractedOcrBitmaps.value = emptyMap()
    }

    fun extractTextFromPhotos(photos: List<ImportPhotoItem>) {
        if (photos.isEmpty()) return
        viewModelScope.launch {
            _isLoadingImport.value = true
            _errorMessage.value = null
            _extractedOcrText.value = null
            _extractedOcrBitmaps.value = emptyMap()
            try {
                val parser = RecipeParser()
                val ocrTargets = photos.filter { it.includeInOcr }.ifEmpty { photos }
                val textParts = mutableListOf<String>()
                val uprightMap = mutableMapOf<String, Bitmap>()

                for ((idx, item) in ocrTargets.withIndex()) {
                    _importStatusMessage.value = if (ocrTargets.size > 1) {
                        "Reading photo ${idx + 1} of ${ocrTargets.size}..."
                    } else {
                        "Reading & orienting photo..."
                    }
                    val ocr = withContext(Dispatchers.IO) {
                        parser.extractTextWithAutoOrientation(item.bitmap)
                    }
                    uprightMap[item.id] = ocr.uprightBitmap
                    if (ocr.text.isNotBlank()) {
                        textParts.add(ocr.text.trim())
                    }
                }

                val combined = textParts.joinToString("\n\n")
                if (combined.isBlank()) {
                    _errorMessage.value = "No text could be recognized in the selected photo(s). Please try clearer photos."
                } else {
                    _extractedOcrBitmaps.value = uprightMap
                    _extractedOcrText.value = combined
                }
            } catch (e: Exception) {
                _errorMessage.value = "Failed to extract text from image(s): ${e.message}"
            } finally {
                _importStatusMessage.value = null
                _isLoadingImport.value = false
            }
        }
    }

    fun convertImagesToRecipe(
        title: String,
        photos: List<ImportPhotoItem>,
        context: Context,
        config: RecipePromptConfig = _promptConfig.value
    ) {
        if (photos.isEmpty()) {
            _errorMessage.value = "Please select at least one photo."
            return
        }
        viewModelScope.launch {
            _isLoadingImport.value = true
            _parsedRecipe.value = null
            _jsonOutput.value = null
            _errorMessage.value = null
            _importSuccessMessage.value = null
            try {
                val parser = RecipeParser()
                val ocrTargets = photos.filter { it.includeInOcr }.ifEmpty { photos }
                val textParts = mutableListOf<String>()
                val uprightMap = mutableMapOf<String, Bitmap>()
                var rotatedCount = 0

                for ((idx, item) in ocrTargets.withIndex()) {
                    _importStatusMessage.value = if (ocrTargets.size > 1) {
                        "Reading photo ${idx + 1} of ${ocrTargets.size}..."
                    } else {
                        "Reading & orienting photo..."
                    }
                    val ocr = withContext(Dispatchers.IO) {
                        parser.extractTextWithAutoOrientation(item.bitmap)
                    }
                    uprightMap[item.id] = ocr.uprightBitmap
                    if (ocr.appliedRotationDegrees != 0) rotatedCount++
                    if (ocr.text.isNotBlank()) {
                        textParts.add(ocr.text.trim())
                    }
                }

                val combinedText = textParts.joinToString("\n\n")
                if (combinedText.isBlank()) {
                    _errorMessage.value = "No text could be recognized in the selected photo(s). Please try clearer photos."
                    return@launch
                }

                _importStatusMessage.value = "Parsing recipe (${config.preset.label})..."
                val parseResult = withContext(Dispatchers.IO) {
                    parser.convertTextToRecipeJson(combinedText, context, config)
                        .map { it.copy(appliedRotationDegrees = if (rotatedCount > 0) 90 else 0) }
                }

                val toAttach = photos.filter { it.attachToRecipe }
                val imagesBytes = if (toAttach.isNotEmpty()) {
                    _importStatusMessage.value = if (toAttach.size > 1) {
                        "Preparing ${toAttach.size} photos for upload..."
                    } else {
                        "Preparing photo for upload..."
                    }
                    withContext(Dispatchers.IO) {
                        toAttach.map { item ->
                            val bmp = uprightMap[item.id] ?: item.bitmap
                            compressBitmapForUpload(bmp, maxDimension = 1024, quality = 85)
                        }
                    }
                } else {
                    emptyList()
                }

                handleParserResult(title, parseResult, imagesBytes)
            } catch (e: Exception) {
                _errorMessage.value = "Error reading recipe from image(s): ${e.message}"
            } finally {
                _importStatusMessage.value = null
                _isLoadingImport.value = false
            }
        }
    }

    fun convertTextToRecipe(
        title: String,
        plainText: String,
        context: Context,
        attachedBitmaps: List<Bitmap> = emptyList(),
        config: RecipePromptConfig = _promptConfig.value
    ) {
        viewModelScope.launch {
            _isLoadingImport.value = true
            _parsedRecipe.value = null
            _jsonOutput.value = null
            _errorMessage.value = null
            _importSuccessMessage.value = null
            try {
                val parser = RecipeParser()

                _importStatusMessage.value = "Parsing recipe (${config.preset.label})..."
                val parseResult = withContext(Dispatchers.IO) {
                    parser.convertTextToRecipeJson(plainText, context, config)
                }

                val imagesBytes = if (attachedBitmaps.isNotEmpty()) {
                    _importStatusMessage.value = if (attachedBitmaps.size > 1) {
                        "Preparing ${attachedBitmaps.size} photos for upload..."
                    } else {
                        "Preparing photo for upload..."
                    }
                    withContext(Dispatchers.IO) {
                        attachedBitmaps.map { bmp ->
                            compressBitmapForUpload(bmp, maxDimension = 1024, quality = 85)
                        }
                    }
                } else {
                    emptyList()
                }

                handleParserResult(title, parseResult, imagesBytes)
            } catch (e: Exception) {
                _errorMessage.value = "There was an error processing this recipe: ${e.message}"
            } finally {
                _importStatusMessage.value = null
                _isLoadingImport.value = false
            }
        }
    }

    private suspend fun handleParserResult(
        userTitle: String,
        result: Result<RecipeParseOutcome>,
        imagesBytes: List<ByteArray> = emptyList()
    ) {
        val outcome = result.getOrElse { exception ->
            _errorMessage.value = exception.message ?: "Error converting recipe."
            return
        }

        _jsonOutput.value = outcome.json

        val parsed = try {
            if (outcome.json.isBlank()) {
                _errorMessage.value = "Parser returned empty recipe data."
                return
            }
            jsonParser.decodeFromString<RecipeParserInput>(outcome.json.trim())
        } catch (e: Exception) {
            e.printStackTrace()
            _errorMessage.value = "Failed to parse recipe data. Unexpected format received."
            return
        }

        _parsedRecipe.value = parsed
        val recipeTitle = userTitle.ifBlank { parsed.title ?: "" }.ifBlank { "Imported Recipe" }

        _importStatusMessage.value = when {
            imagesBytes.size > 1 -> "Uploading recipe & ${imagesBytes.size} photos..."
            imagesBytes.size == 1 -> "Uploading recipe & photo..."
            else -> "Uploading recipe..."
        }

        val saveResult = saveParsedRecipeSuspending(recipeTitle, parsed, imagesBytes)
        saveResult.fold(
            onSuccess = {
                val engineNote = if (outcome.usedOnDeviceAi) {
                    "On-device AI"
                } else {
                    val reason = outcome.aiFallbackReason?.let { " - $it" }.orEmpty()
                    "Local parser$reason"
                }
                val photoNote = if (imagesBytes.size > 1) ", ${imagesBytes.size} photos" else ""
                val rotationNote = if (outcome.appliedRotationDegrees != 0) ", auto-rotated" else ""
                _importSuccessMessage.value = "Recipe \"$recipeTitle\" imported ($engineNote$photoNote$rotationNote)"
            },
            onFailure = { error ->
                _errorMessage.value = error.message ?: "Recipe was parsed, but upload failed."
            }
        )
    }

    private suspend fun saveParsedRecipeSuspending(
        title: String,
        parsed: RecipeParserInput,
        imagesBytes: List<ByteArray> = emptyList()
    ): Result<Int> {
        val ingredients = parsed.ingredients.orEmpty().map { ingredientInput ->
            Ingredient(
                name = ingredientInput.name ?: "",
                measurement = ingredientInput.measurement ?: "item",
                value = ingredientInput.value ?: 1f,
                id = 0,
                sortOrder = 0,
            )
        }

        val methods = parsed.methods.orEmpty().map { methodInput ->
            Method(
                value = methodInput.value ?: "",
                id = 0,
                sortOrder = 0,
            )
        }

        val dividers = parsed.dividers.orEmpty().map { dividerInput ->
            val dividerIngredients = dividerInput.ingredients.orEmpty().map { dividerIngredientInput ->
                Ingredient(
                    name = dividerIngredientInput.name ?: "",
                    measurement = dividerIngredientInput.measurement ?: "item",
                    value = dividerIngredientInput.value ?: 1f,
                    id = 0,
                    sortOrder = 0,
                )
            }

            Divider(
                id = 0,
                title = dividerInput.title ?: "",
                sortOrder = 0,
                ingredients = dividerIngredients,
                recipeId = 0
            )
        }

        val equipments = parsed.equipments.orEmpty().mapIndexed { idx, eqInput ->
            Equipment(
                id = 0,
                name = eqInput.name ?: "",
                sortOrder = idx
            )
        }

        val portionUnit = RecipeParser().normalizePortionMeasurement(parsed.portion?.measurement.orEmpty())

        return saveRecipeSuspending(
            recipe = RecipeRequest(
                id = 0,
                name = title.ifBlank { "Imported Recipe" },
                type = "",
                url = parsed.url ?: ""
            ),
            portion = Portion(
                id = 0,
                value = (parsed.portion?.value ?: 1f).let { if (it <= 0f) 1f else it },
                measurement = portionUnit
            ),
            ingredients = ingredients,
            methods = methods,
            dividers = dividers,
            equipments = equipments,
            newImagesBytes = imagesBytes
        )
    }

    private suspend fun refreshRecipesSuspending(search: String? = null) {
        try {
            val endpoints = Endpoints()
            val recipes: List<Recipe> = endpoints.getRecipes(search) ?: listOf()
            _uiState.update {
                it.copy(
                    recipes = recipes,
                    isLoading = false
                )
            }
            val ingredients = endpoints.getIngredients()
            if (ingredients != null) {
                val uniqueIngredientNames = ingredients.map { it.name }.distinct()
                _uiState.update {
                    it.copy(availableIngredients = uniqueIngredientNames)
                }
            }
        } catch (e: Exception) {
            println("Error refreshing recipes: ${e.message}")
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private fun getRecipes(search: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true) }
            refreshRecipesSuspending(search)
        }
    }

    suspend fun saveRecipeSuspending(
        recipe: RecipeRequest,
        portion: Portion,
        ingredients: List<Ingredient>,
        methods: List<Method>,
        dividers: List<Divider>?,
        equipments: List<Equipment>? = null,
        newImagesBytes: List<ByteArray> = emptyList(),
        replacedImages: Map<Int, ByteArray> = emptyMap(),
        deletedImageIds: List<Int> = emptyList(),
        coverImageId: Int? = null,
        coverNewImageIndex: Int? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val endpoints = Endpoints()

        val recipeResponse = endpoints.updateOrCreateRecipe(recipe).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        val recipeIdToUse = recipeResponse.id
        if (recipeIdToUse == 0) {
            return@withContext Result.failure(Exception("Server did not return a valid recipe ID."))
        }

        val warnings = mutableListOf<String>()

        endpoints.updateOrCreatePortion(portion, recipeIdToUse).onFailure {
            warnings.add(it.message ?: "portion")
        }
        endpoints.addOrUpdateIngredients(ingredients, recipeIdToUse).onFailure {
            return@withContext Result.failure(it)
        }
        endpoints.addOrUpdateMethods(methods, recipeIdToUse).onFailure {
            return@withContext Result.failure(it)
        }

        if (equipments != null) {
            endpoints.addOrUpdateEquipment(equipments, recipeIdToUse).onFailure {
                warnings.add(it.message ?: "equipment")
            }
        }

        if (dividers != null) {
            if (dividers.isEmpty()) {
                endpoints.deleteDividers(recipeIdToUse).onFailure {
                    warnings.add(it.message ?: "clear dividers")
                }
            } else {
                for (divider in dividers) {
                    val dividerResult = endpoints.addDivider(recipeIdToUse, divider)
                    dividerResult.onSuccess { savedDivider ->
                        val dividerIngredients = divider.ingredients.orEmpty()
                        if (dividerIngredients.isNotEmpty()) {
                            endpoints.addIngredientsToDivider(recipeIdToUse, savedDivider.id, dividerIngredients)
                                .onFailure { warnings.add(it.message ?: "divider ingredients") }
                        }
                    }.onFailure {
                        warnings.add(it.message ?: "divider")
                    }
                }
            }
        }

        // Delete removed gallery images
        for (imgId in deletedImageIds) {
            endpoints.deleteImage(imgId).onFailure {
                warnings.add(it.message ?: "delete image")
            }
        }

        // Replace rotated existing gallery images in-place
        for ((imgId, bytes) in replacedImages) {
            endpoints.replaceImage(imgId, createMultipartFromBytes(bytes, "image", "recipe-img-$imgId.jpg"))
                .onFailure { warnings.add(it.message ?: "rotate image") }
        }

        // Upload newly added images
        var resolvedCoverId: Int? = coverImageId
        if (newImagesBytes.isNotEmpty()) {
            val parts = createMultipartsFromBytes(newImagesBytes, recipeIdToUse)
            val uploadResult = endpoints.addImages(parts, recipeIdToUse)
            uploadResult.onSuccess { updatedRecipe ->
                if (coverNewImageIndex != null) {
                    val allImgs = updatedRecipe.allImages()
                    if (allImgs.size >= newImagesBytes.size) {
                        val newlyAdded = allImgs.takeLast(newImagesBytes.size)
                        newlyAdded.getOrNull(coverNewImageIndex)?.let { target ->
                            resolvedCoverId = target.id
                        }
                    }
                }
            }.onFailure { err ->
                refreshRecipesSuspending()
                return@withContext Result.failure(Exception("Recipe saved, but photo upload failed: ${err.message}"))
            }
        }

        // Set cover image if selected
        if (resolvedCoverId != null && resolvedCoverId!! > 0) {
            endpoints.setCoverImage(resolvedCoverId!!).onFailure {
                warnings.add(it.message ?: "set cover image")
            }
        }

        refreshRecipesSuspending()
        if (_selectedRecipeDetail.value?.id == recipeIdToUse) {
            endpoints.getRecipe(recipeIdToUse).onSuccess { detail ->
                _selectedRecipeDetail.value = detail
            }
        }

        if (warnings.isNotEmpty()) {
            Result.failure(Exception("Recipe saved with warnings: ${warnings.joinToString("; ")}"))
        } else {
            Result.success(recipeIdToUse)
        }
    }

    fun saveRecipe(
        recipe: RecipeRequest,
        portion: Portion,
        ingredients: List<Ingredient>,
        methods: List<Method>,
        dividers: List<Divider>?,
        equipments: List<Equipment>? = null,
        newImagesBytes: List<ByteArray> = emptyList(),
        replacedImages: Map<Int, ByteArray> = emptyMap(),
        deletedImageIds: List<Int> = emptyList(),
        coverImageId: Int? = null,
        coverNewImageIndex: Int? = null
    ) {
        viewModelScope.launch {
            val result = saveRecipeSuspending(
                recipe = recipe,
                portion = portion,
                ingredients = ingredients,
                methods = methods,
                dividers = dividers,
                equipments = equipments,
                newImagesBytes = newImagesBytes,
                replacedImages = replacedImages,
                deletedImageIds = deletedImageIds,
                coverImageId = coverImageId,
                coverNewImageIndex = coverNewImageIndex
            )
            result.onFailure { err ->
                _errorMessage.value = err.message
                println("Error saving recipe: ${err.message}")
            }
        }
    }

    fun onSearch(search: String) {
        getRecipes(search)
    }

    fun createMultipartFromBytes(
        imageBytes: ByteArray,
        partName: String = "image",
        filename: String = "recipe.jpg"
    ): MultipartBody.Part {
        val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
        return MultipartBody.Part.createFormData(partName, filename, requestBody)
    }

    fun createMultipartsFromBytes(imagesBytes: List<ByteArray>, recipeId: Int): List<MultipartBody.Part> {
        return imagesBytes.mapIndexed { idx, bytes ->
            createMultipartFromBytes(bytes, partName = "images", filename = "recipe-$recipeId-${idx + 1}.jpg")
        }
    }

    fun onFilterOrSort(selectedIngredientNames: List<String>, sortKey: String = "", sortDirection: String = "") {
        val combinedIngredientNames = selectedIngredientNames.joinToString(",")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val endpoints = Endpoints()
                val recipes: List<Recipe> = endpoints.getRecipes("", combinedIngredientNames, sortKey, sortDirection) ?: listOf()
                _uiState.update {
                    it.copy(
                        recipes = recipes,
                        isLoading = false,
                        selectedSortDirection = sortDirection,
                        selectedSortKey = sortKey
                    )
                }
            } catch (e: Exception) {
                println("Error: ${e.message}")
            }
        }
    }

    fun getIngredients() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val endpoints = Endpoints()
                val ingredients: List<Ingredient>? = endpoints.getIngredients()
                if (ingredients != null) {
                    val uniqueIngredientNames = ingredients.map { it.name }.distinct()
                    _uiState.update {
                        it.copy(availableIngredients = uniqueIngredientNames)
                    }
                }
            } catch (e: Exception) {
                println("Error: ${e.message}")
            }
        }
    }

    fun onReorder() {
        _uiState.update { it.copy(isReordered = true) }
    }

    fun onReset() {
        _uiState.update { it.copy(shouldReset = true) }
    }

    fun onSaveReset() {
        _uiState.update { it.copy(shouldReset = false, isReordered = false) }
    }

    fun onSaveReorder(newOrderRecipes: List<Recipe>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val endpoints = Endpoints()
                val recipes: List<Recipe> = endpoints.reorderRecipes(newOrderRecipes) ?: listOf()
                _uiState.update {
                    it.copy(
                        recipes = recipes,
                        isLoading = false,
                        shouldReset = false,
                        isReordered = false
                    )
                }
            } catch (e: Exception) {
                println("Error: ${e.message}")
            }
        }
    }

    fun onSplitViewToggle() {
        _uiState.update { currentState ->
            currentState.copy(isTypeSplitView = !currentState.isTypeSplitView)
        }
    }

    fun onDeleteRecipe(recipe: Recipe) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val endpoints = Endpoints()
                endpoints.deleteRecipe(recipe.id)
                if (_selectedRecipeDetail.value?.id == recipe.id) {
                    _selectedRecipeDetail.value = null
                }
                val recipes = endpoints.getRecipes("") ?: listOf()
                _uiState.update { it.copy(recipes = recipes) }
            } catch (e: Exception) {
                println("Error: ${e.message}")
            }
        }
    }

    fun onCookingModeToggle() {
        _uiState.update { currentState ->
            currentState.copy(isCookingModeOn = !currentState.isCookingModeOn)
        }
    }

    fun onResetParsedRecipe() {
        _parsedRecipe.value = null
        _jsonOutput.value = null
        _errorMessage.value = null
        _importStatusMessage.value = null
        _extractedOcrText.value = null
        _extractedOcrBitmaps.value = emptyMap()
    }

    init {
        getRecipes()
    }
}

fun byteArrayToBitmap(bytes: ByteArray): Bitmap {
    return decodeByteArraySafely(bytes, 1024) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}

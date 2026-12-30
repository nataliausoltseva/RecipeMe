package com.example.recipe.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import com.example.recipe.helpers.DEFAULT_PROMPT_TEMPLATE
import com.example.recipe.helpers.RecipePromptConfig
import com.example.recipe.helpers.RecipeSourcePreset
import com.example.recipe.helpers.UnitPreference
import com.example.recipe.helpers.getResizedBitmap
import com.example.recipe.helpers.rotateBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import coil.compose.AsyncImage
import com.example.recipe.data.ImportPhotoItem
import com.example.recipe.data.Recipe
import com.example.recipe.data.RecipeViewModel
import java.util.UUID
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyStaggeredGridState
import java.lang.IllegalArgumentException
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.iterator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeListScreen(
    recipeViewModel: RecipeViewModel,
    onNavigateRecipeView: (id: String) -> Unit,
    onNavigateRecipeEdit: (id: String) -> Unit,
) {
    val recipesUIState by recipeViewModel.uiState.collectAsState()
    val isLoading by recipeViewModel.isLoadingImport.collectAsState()
    val errorMessage by recipeViewModel.errorMessage.collectAsState()
    val importStatusMessage by recipeViewModel.importStatusMessage.collectAsState()
    val importSuccessMessage by recipeViewModel.importSuccessMessage.collectAsState()
    val extractedOcrText by recipeViewModel.extractedOcrText.collectAsState()
    val extractedOcrBitmaps by recipeViewModel.extractedOcrBitmaps.collectAsState()
    val promptConfig by recipeViewModel.promptConfig.collectAsState()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        recipeViewModel.loadPromptConfig(context)
    }

    var search by remember { mutableStateOf("") }
    var showFilterDialog = remember { mutableStateOf(false) }

    var showGeminiTextField = remember { mutableStateOf(false) }

    var isReorderingActivated = remember { mutableStateOf(false) }

    LaunchedEffect(importSuccessMessage) {
        val message = importSuccessMessage
        if (message != null) {
            showGeminiTextField.value = false
            recipeViewModel.onResetParsedRecipe()
            recipeViewModel.consumeImportSuccessMessage()
            snackbarHostState.showSnackbar(message)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchInput(
                search = search,
                onValueChange = {
                    search = it
                    recipeViewModel.onSearch(it)
                }
            )
            LayoutToggle(
                onToggle = {
                    recipeViewModel.onSplitViewToggle()
                },
                isSplitView = recipesUIState.isTypeSplitView,
            )
            Filter(
                onToggle = { showFilterDialog.value = !showFilterDialog.value },
            )
        }
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            if (recipesUIState.isTypeSplitView) {
                RecipeSplitList(
                    recipes = recipesUIState.recipes,
                    onView = {
                        onNavigateRecipeView(it.id.toString())
                    },
                )
            } else {
                var list by remember { mutableStateOf(recipesUIState.recipes) }
                if (recipesUIState.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }

                } else {
                    RecipeList(
                        recipes = recipesUIState.recipes,
                        onView = {
                            onNavigateRecipeView(it.id.toString())
                        },
                        onReorder = {
                            recipeViewModel.onReorder()
                            list = it
                        },
                        shouldReset = recipesUIState.shouldReset,
                        onSaveReset = { recipeViewModel.onSaveReset() },
                        isSortedByOrder = recipesUIState.selectedSortKey == "sortOrder",
                        isReorderingActivated = isReorderingActivated.value
                    )
                }

                if (recipesUIState.isReordered) {
                    FloatingActionButton(
                        onClick = {
                            recipeViewModel.onReset()
                            isReorderingActivated.value = false
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp, 16.dp, 210.dp, 16.dp)
                    ) {
                        val tooltipState = rememberTooltipState()
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                            tooltip = {
                                PlainTooltip {
                                    Text("Revert list of recipes to previous state.")
                                }
                            },
                            state = tooltipState
                        ) {
                            Revert()
                        }
                    }
                    FloatingActionButton(
                        onClick = { recipeViewModel.onSaveReorder(list) },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp, 16.dp, 145.dp, 16.dp)
                    ) {
                        val tooltipState = rememberTooltipState()
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                            tooltip = {
                                PlainTooltip {
                                    Text("Save the order of the recipes.")
                                }
                            },
                            state = tooltipState
                        ) {
                            Save()
                        }
                    }
                } else {
                    if (!isReorderingActivated.value && !recipesUIState.recipes.isEmpty()) {
                        FloatingActionButton(
                            onClick = { isReorderingActivated.value = true },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp, 16.dp, 145.dp, 16.dp)
                        ) {
                            val tooltipState = rememberTooltipState()
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                                tooltip = {
                                    PlainTooltip {
                                        Text("Reordering mode is off")
                                    }
                                },
                                state = tooltipState
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Reorder Icon",
                                    modifier = Modifier
                                        .size(45.dp)
                                )
                            }
                        }
                    }
                }

                if (isReorderingActivated.value && !recipesUIState.isReordered) {
                    FloatingActionButton(
                        onClick = { isReorderingActivated.value = false },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp, 16.dp, 145.dp, 16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Cancel Reorder Icon",
                            modifier = Modifier
                                .size(45.dp)
                        )
                    }
                }
            }

            FloatingActionButton(
                onClick = { onNavigateRecipeEdit("0") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                Add()
            }

            FloatingActionButton(
                onClick = { showGeminiTextField.value = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp, 16.dp, 80.dp, 16.dp)
            ) {
                Text("Import")
            }
        }

        if (showFilterDialog.value) {
            FilterAndSortDialog(
                selectedIngredientNames = recipesUIState.selectedIngredientNames,
                selectedSortKey = recipesUIState.selectedSortKey,
                selectedSortDirection = recipesUIState.selectedSortDirection,
                availableIngredientNames = recipesUIState.availableIngredients,
                onApply = { selectedNames, sortKey, sortDirection ->
                    if (recipesUIState.selectedSortKey == "sortOrder" && sortKey != "sortOrder" && recipesUIState.isReordered) {
                        recipeViewModel.onReset()
                    }
                    recipeViewModel.onFilterOrSort(selectedNames, sortKey, sortDirection)
                    showFilterDialog.value = false
                },
                onClose = { showFilterDialog.value = false}
            )
        }

        if (showGeminiTextField.value || isLoading) {
            RecipeImportDialog(
                promptConfig = promptConfig,
                onPromptConfigChange = { updated ->
                    recipeViewModel.updatePromptConfig(context, updated)
                },
                onPromptConfigReset = {
                    recipeViewModel.resetPromptConfig(context)
                },
                onTextImport = { title, text, attachedBitmaps, config ->
                    recipeViewModel.convertTextToRecipe(title, text, context, attachedBitmaps, config)
                },
                onImagesImport = { title, photos, config ->
                    recipeViewModel.convertImagesToRecipe(title, photos, context, config)
                },
                onExtractText = { photos ->
                    recipeViewModel.extractTextFromPhotos(photos)
                },
                extractedOcrText = extractedOcrText,
                extractedOcrBitmaps = extractedOcrBitmaps,
                onConsumeExtractedText = { recipeViewModel.consumeExtractedOcrText() },
                onClose = {
                    showGeminiTextField.value = false
                    recipeViewModel.clearErrorMessage()
                },
                isLoading = isLoading,
                statusMessage = importStatusMessage,
                errorMessage = errorMessage
            )
        }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(bottom = 84.dp, start = 16.dp, end = 16.dp)
        )
    }
}

@Composable
fun RecipeImportDialog(
    promptConfig: RecipePromptConfig,
    onPromptConfigChange: (RecipePromptConfig) -> Unit,
    onPromptConfigReset: () -> Unit,
    onTextImport: (String, String, List<Bitmap>, RecipePromptConfig) -> Unit,
    onImagesImport: (String, List<ImportPhotoItem>, RecipePromptConfig) -> Unit,
    onExtractText: (List<ImportPhotoItem>) -> Unit,
    extractedOcrText: String?,
    extractedOcrBitmaps: Map<String, Bitmap>,
    onConsumeExtractedText: () -> Unit,
    onClose: () -> Unit,
    isLoading: Boolean,
    statusMessage: String?,
    errorMessage: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isImageMode by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var selectedPhotos by remember { mutableStateOf<List<ImportPhotoItem>>(emptyList()) }
    var tempPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var isDecodingImage by remember { mutableStateOf(false) }
    var localImageError by remember { mutableStateOf<String?>(null) }
    var showPromptSettings by remember { mutableStateOf(false) }
    var showTemplateEditor by remember { mutableStateOf(false) }

    LaunchedEffect(extractedOcrText, extractedOcrBitmaps) {
        if (!extractedOcrText.isNullOrBlank()) {
            if (extractedOcrBitmaps.isNotEmpty()) {
                selectedPhotos = selectedPhotos.map { item ->
                    val upright = extractedOcrBitmaps[item.id]
                    if (upright != null) item.copy(bitmap = upright) else item
                }
            }
            text = extractedOcrText
            isImageMode = false
            onConsumeExtractedText()
        }
    }

    val loadBitmapsFromUris: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            isDecodingImage = true
            localImageError = null
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        getResizedBitmap(context, uri, 2048, 2048)?.let { bmp ->
                            ImportPhotoItem(
                                id = UUID.randomUUID().toString(),
                                bitmap = bmp
                            )
                        }
                    }
                }
                isDecodingImage = false
                if (loaded.isNotEmpty()) {
                    selectedPhotos = selectedPhotos + loaded
                } else {
                    localImageError = "Could not load selected image(s). Please try another photo."
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val path = tempPhotoPath
        if (success && path != null) {
            val file = File(path)
            if (file.exists()) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                loadBitmapsFromUris(listOf(uri))
            } else {
                localImageError = "Captured photo file could not be found."
            }
        }
    }

    val launchCamera = {
        try {
            localImageError = null
            val tempFile = File.createTempFile("recipe_cam_", ".jpg", context.cacheDir).apply {
                deleteOnExit()
            }
            tempPhotoPath = tempFile.absolutePath
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                tempFile
            )
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            localImageError = "Could not open camera: ${e.message}"
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            launchCamera()
        } else {
            localImageError = "Camera permission is required to take a recipe photo."
        }
    }

    val pickImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            loadBitmapsFromUris(uris)
        }
    }

    val activeBusy = isLoading || isDecodingImage
    val displayError = errorMessage ?: localImageError
    val attachCount = selectedPhotos.count { it.attachToRecipe }
    val ocrCount = selectedPhotos.count { it.includeInOcr }

    AlertDialog(
        title = { Text("Import Recipe (On-Device AI)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (displayError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.Red, RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Text(displayError, color = Color.Red, fontSize = 13.sp)
                    }
                }

                if (isLoading && !statusMessage.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(statusMessage, fontSize = 13.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Button(
                        onClick = { isImageMode = false },
                        enabled = !activeBusy,
                        colors = if (!isImageMode) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text("Paste Text")
                    }
                    Button(
                        onClick = { isImageMode = true },
                        enabled = !activeBusy,
                        colors = if (isImageMode) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text(if (selectedPhotos.isNotEmpty()) "Photos (${selectedPhotos.size})" else "Photo / Image")
                    }
                }

                TextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Recipe Title (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    enabled = !activeBusy,
                )

                if (!isImageMode) {
                    TextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Paste plain text recipe") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 220.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                        maxLines = 10,
                        enabled = !activeBusy
                    )
                    if (selectedPhotos.isNotEmpty()) {
                        Text(
                            text = if (attachCount > 0) {
                                "$attachCount photo(s) will be attached to this recipe."
                            } else {
                                "No photos marked to save (toggle 'Save' on the Photos tab to attach)."
                            },
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        if (isDecodingImage) {
                            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                            Text("Loading image(s)...", fontSize = 12.sp, color = Color.Gray)
                        }

                        if (selectedPhotos.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                selectedPhotos.forEachIndexed { index, item ->
                                    Card(
                                        modifier = Modifier.width(164.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(6.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(110.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                            ) {
                                                Image(
                                                    bitmap = item.bitmap.asImageBitmap(),
                                                    contentDescription = "Recipe photo ${index + 1}",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(4.dp)
                                                        .background(
                                                            Color.Black.copy(alpha = 0.6f),
                                                            RoundedCornerShape(4.dp)
                                                        )
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        "Page ${index + 1}",
                                                        color = Color.White,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        selectedPhotos = selectedPhotos.filterNot { it.id == item.id }
                                                    },
                                                    enabled = !activeBusy,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(26.dp)
                                                        .padding(2.dp)
                                                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Remove photo",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceEvenly,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        if (index > 0) {
                                                            val mutable = selectedPhotos.toMutableList()
                                                            val moved = mutable.removeAt(index)
                                                            mutable.add(index - 1, moved)
                                                            selectedPhotos = mutable
                                                        }
                                                    },
                                                    enabled = !activeBusy && index > 0,
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                        contentDescription = "Move left",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            val rotated = withContext(Dispatchers.IO) {
                                                                rotateBitmap(item.bitmap, 90f)
                                                            }
                                                            selectedPhotos = selectedPhotos.map {
                                                                if (it.id == item.id) it.copy(bitmap = rotated) else it
                                                            }
                                                        }
                                                    },
                                                    enabled = !activeBusy,
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                                                        contentDescription = "Rotate 90 degrees",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        if (index < selectedPhotos.lastIndex) {
                                                            val mutable = selectedPhotos.toMutableList()
                                                            val moved = mutable.removeAt(index)
                                                            mutable.add(index + 1, moved)
                                                            selectedPhotos = mutable
                                                        }
                                                    },
                                                    enabled = !activeBusy && index < selectedPhotos.lastIndex,
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = "Move right",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                FilterChip(
                                                    selected = item.includeInOcr,
                                                    onClick = {
                                                        selectedPhotos = selectedPhotos.map {
                                                            if (it.id == item.id) it.copy(includeInOcr = !it.includeInOcr) else it
                                                        }
                                                    },
                                                    enabled = !activeBusy,
                                                    label = { Text("OCR", fontSize = 10.sp) }
                                                )
                                                FilterChip(
                                                    selected = item.attachToRecipe,
                                                    onClick = {
                                                        selectedPhotos = selectedPhotos.map {
                                                            if (it.id == item.id) it.copy(attachToRecipe = !it.attachToRecipe) else it
                                                        }
                                                    },
                                                    enabled = !activeBusy,
                                                    label = { Text("Save", fontSize = 10.sp) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$ocrCount OCR • $attachCount saved",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )
                                TextButton(
                                    onClick = { onExtractText(selectedPhotos) },
                                    enabled = !activeBusy
                                ) {
                                    Text("Extract to Text", fontSize = 12.sp)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val hasCameraPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED

                                    if (hasCameraPermission) {
                                        launchCamera()
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                enabled = !activeBusy
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Camera,
                                    contentDescription = "Take Photo",
                                    modifier = Modifier.padding(end = 4.dp).size(18.dp)
                                )
                                Text(if (selectedPhotos.isEmpty()) "Take Photo" else "Add Photo")
                            }

                            OutlinedButton(
                                onClick = { pickImagesLauncher.launch("image/*") },
                                enabled = !activeBusy
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = "Gallery",
                                    modifier = Modifier.padding(end = 4.dp).size(18.dp)
                                )
                                Text("Gallery")
                            }
                        }
                    }
                }

                // Expandable Prompt & Parsing Settings
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp))
                        .clickable(enabled = !activeBusy) { showPromptSettings = !showPromptSettings },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Prompt settings",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Prompt & Parsing (${promptConfig.preset.label})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        val arrowRotation by animateFloatAsState(
                            targetValue = if (showPromptSettings) 180f else 0f
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Toggle prompt settings",
                            modifier = Modifier.rotate(arrowRotation)
                        )
                    }
                }

                if (showPromptSettings) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Source style:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RecipeSourcePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = promptConfig.preset == preset,
                                    onClick = { onPromptConfigChange(promptConfig.copy(preset = preset)) },
                                    enabled = !activeBusy,
                                    label = { Text(preset.label, fontSize = 12.sp) }
                                )
                            }
                        }

                        Text("Unit preference:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UnitPreference.entries.forEach { pref ->
                                FilterChip(
                                    selected = promptConfig.unitPreference == pref,
                                    onClick = { onPromptConfigChange(promptConfig.copy(unitPreference = pref)) },
                                    enabled = !activeBusy,
                                    label = { Text(pref.label, fontSize = 12.sp) }
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = promptConfig.extractDividers,
                                onCheckedChange = {
                                    onPromptConfigChange(promptConfig.copy(extractDividers = it))
                                },
                                enabled = !activeBusy
                            )
                            Text("Detect sections (dividers)", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = promptConfig.detectEquipment,
                                onCheckedChange = {
                                    onPromptConfigChange(promptConfig.copy(detectEquipment = it))
                                },
                                enabled = !activeBusy
                            )
                            Text("Detect equipment", fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = promptConfig.ignoreNonRecipeText,
                                onCheckedChange = {
                                    onPromptConfigChange(promptConfig.copy(ignoreNonRecipeText = it))
                                },
                                enabled = !activeBusy
                            )
                            Text("Ignore stories, ads & ratings", fontSize = 13.sp)
                        }

                        OutlinedTextField(
                            value = promptConfig.customInstructions,
                            onValueChange = {
                                onPromptConfigChange(promptConfig.copy(customInstructions = it))
                            },
                            label = { Text("Custom instructions") },
                            placeholder = {
                                Text("e.g. Two columns, ingredients on left, translate to English", fontSize = 12.sp)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 4,
                            enabled = !activeBusy
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { showTemplateEditor = true },
                                enabled = !activeBusy
                            ) {
                                Text(
                                    if (promptConfig.customPromptTemplate.isNotBlank()) {
                                        "Edit full prompt template (custom)"
                                    } else {
                                        "Edit full prompt template"
                                    },
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(
                                onClick = onPromptConfigReset,
                                enabled = !activeBusy
                            ) {
                                Text("Reset", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        onDismissRequest = { if (!isLoading) onClose() },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isImageMode && selectedPhotos.isNotEmpty()) {
                        onImagesImport(title, selectedPhotos, promptConfig)
                    } else {
                        val toAttach = selectedPhotos.filter { it.attachToRecipe }.map { it.bitmap }
                        onTextImport(title, text, toAttach, promptConfig)
                    }
                },
                enabled = !activeBusy && (if (isImageMode) selectedPhotos.isNotEmpty() else text.isNotBlank())
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text("Import")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onClose() },
                enabled = !isLoading
            ) {
                Text("Cancel")
            }
        }
    )

    if (showTemplateEditor) {
        PromptTemplateEditorDialog(
            initialTemplate = promptConfig.customPromptTemplate.ifBlank { DEFAULT_PROMPT_TEMPLATE },
            onSave = { newTemplate ->
                val cleaned = if (newTemplate.trim() == DEFAULT_PROMPT_TEMPLATE.trim()) "" else newTemplate
                onPromptConfigChange(promptConfig.copy(customPromptTemplate = cleaned))
                showTemplateEditor = false
            },
            onReset = {
                onPromptConfigChange(promptConfig.copy(customPromptTemplate = ""))
                showTemplateEditor = false
            },
            onDismiss = { showTemplateEditor = false }
        )
    }
}

@Composable
fun PromptTemplateEditorDialog(
    initialTemplate: String,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var templateText by remember(initialTemplate) { mutableStateOf(initialTemplate) }

    AlertDialog(
        title = { Text("Edit Prompt Template") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Placeholders: {{INSTRUCTIONS}}, {{SCHEMA}}, {{RECIPE_TEXT}}. If omitted, they are appended automatically.",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
                OutlinedTextField(
                    value = templateText,
                    onValueChange = { templateText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp, max = 380.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                )
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onSave(templateText) }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onReset) {
                    Text("Reset to Default")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecipeSplitList(
    recipes: List<Recipe>,
    onView: (recipe: Recipe) -> Unit
) {
    val typeOrder = remember {
        listOf("breakfast", "lunch", "dinner", "dessert", "snack")
    }

    var collapsedCategories by remember { mutableStateOf(setOf<String>()) }

    val groupedByType: Map<String, List<Recipe>> = remember(recipes) {
        recipes.groupBy { it.type.lowercase() }
    }

    val orderedGroupedRecipes: List<Pair<String, List<Recipe>>> = remember(groupedByType, typeOrder) {
        val result = mutableListOf<Pair<String, List<Recipe>>>()
        typeOrder.forEach { desiredType ->
            groupedByType[desiredType]?.let { recipesForType ->
                val displayType = desiredType.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                result.add(Pair(displayType, recipesForType))
            }
        }

        val remainingTypes = groupedByType.keys - typeOrder.toSet()
        remainingTypes.sorted().forEach { remainingType ->
            groupedByType[remainingType]?.let { recipesForType ->
                val displayType = remainingType.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                result.add(Pair(displayType, recipesForType))
            }
        }
        result
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        orderedGroupedRecipes.forEachIndexed { index, (type, recipesOfType) ->
            stickyHeader {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 20.dp)
                        .clickable {
                            collapsedCategories = if (collapsedCategories.contains(type)) {
                                collapsedCategories - type
                            } else {
                                collapsedCategories + type
                            }
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (type.isNotBlank()) type else "Uncategorized",
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp),
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        val isCollapsed = collapsedCategories.contains(type)
                        val rotationAngle by animateFloatAsState(targetValue = if (isCollapsed) 0f else 180f)
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isCollapsed) "Expand" else "Collapse",
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .rotate(rotationAngle)
                        )
                    }
                }
            }
            if (!collapsedCategories.contains(type)) {
                items(
                    items = recipesOfType,
                    key = { recipe -> recipe.id }
                ) { recipe ->
                    RecipeCard(
                        recipe = recipe,
                        onView = { onView(recipe) },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
            if (index < orderedGroupedRecipes.size - 1) {
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
fun RecipeList(
    recipes: List<Recipe>,
    onView: (recipe: Recipe) -> Unit,
    onReorder: (List<Recipe>) -> Unit,
    shouldReset: Boolean,
    onSaveReset: () -> Unit,
    isSortedByOrder: Boolean,
    isReorderingActivated: Boolean,
) {
    val view = LocalView.current

    var list by remember { mutableStateOf(recipes) }

    LaunchedEffect(recipes, shouldReset) {
        if (list !== recipes || shouldReset) {
            list = recipes

            if (shouldReset) {
                onSaveReset()
            }
        }
    }

    val lazyStaggeredGridState = rememberLazyStaggeredGridState()
    val reorderableLazyStaggeredGridState = rememberReorderableLazyStaggeredGridState(lazyStaggeredGridState) { from, to ->
        if (isSortedByOrder && isReorderingActivated) {
            list = list.toMutableList().apply {
                add(to.index, removeAt(from.index))
            }
            onReorder(list)
        }
    }

    LazyVerticalStaggeredGrid(
        state = lazyStaggeredGridState,
        columns = StaggeredGridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(5.dp),
        verticalItemSpacing = 4.dp,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        content = {
            items(list, key = { it.id.toString() }) { recipe ->
                ReorderableItem(reorderableLazyStaggeredGridState, key = recipe.id.toString()) { isDragging ->
                    val elevation by animateDpAsState(if (isDragging && isSortedByOrder && isReorderingActivated) 4.dp else 0.dp)
                    Surface (shadowElevation = elevation) {
                        var modifier = Modifier.fillMaxWidth()
                        if (isSortedByOrder && isReorderingActivated) {
                            modifier = modifier.draggableHandle(
                                onDragStarted = {
                                    if (isSortedByOrder) {
                                        ViewCompat.performHapticFeedback(
                                            view,
                                            HapticFeedbackConstantsCompat.GESTURE_START
                                        )
                                    }
                                },
                                onDragStopped = {
                                    if (isSortedByOrder) {
                                        ViewCompat.performHapticFeedback(
                                            view,
                                            HapticFeedbackConstantsCompat.GESTURE_END
                                        )
                                    }
                                },
                            )
                        }
                        RecipeCard(
                            recipe = recipe,
                            onView = { onView(it) },
                            modifier = modifier
                        )
                    }
                }
            }
        }
    )
}

@Composable
fun RecipeCard(
    recipe: Recipe,
    onView: (recipe: Recipe) -> Unit,
    modifier: Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clickable { onView(recipe) }
    ) {
        val decodedImageBytes = recipe.image?.url?.let { url ->
            remember(url) {
                try {
                    Base64.decode(url, Base64.DEFAULT)
                } catch (e: IllegalArgumentException) {
                    null // Handle invalid Base64 string
                }
            }
        }

        if (decodedImageBytes != null) {
            AsyncImage(
                model = decodedImageBytes,
                contentDescription = recipe.name + " image",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                contentScale = ContentScale.FillWidth,
            )
        }

        Row(
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = if (decodedImageBytes == null) 10.dp else 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (recipe.type != "") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = recipe.name,
                        textAlign = TextAlign.Start,
                        fontWeight = FontWeight.Bold,
                        overflow = TextOverflow.Visible
                    )
                    if (recipe.portion != null) {
                        Text(
                            text = " ${recipe.portion.value} ${recipe.portion.measurement}",
                            modifier = Modifier.padding(start = 5.dp),
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = recipe.type,
                    fontStyle = FontStyle.Italic,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            } else {
                Text(
                    text = recipe.name,
                    textAlign = TextAlign.Start,
                    fontWeight = FontWeight.Bold,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.weight(1f)
                )
                if (recipe.portion != null) {
                    Text(
                        text = "${recipe.portion.value} ${recipe.portion.measurement}",
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 5.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Ingredients:",
                overflow = TextOverflow.Ellipsis,
            )

            var itemLabel = "item"

            if (recipe.ingredients == null || recipe.ingredients.size > 1) {
                itemLabel = "items"
            }

            Text(
                text = "${recipe.ingredients?.size ?: 0} $itemLabel", // Simplified string concat
                fontStyle = FontStyle.Italic,
                overflow = TextOverflow.Ellipsis
            )
        }

        val ingredientsList = remember(recipe.ingredients) { recipe.ingredients ?: emptyList() }
        if (ingredientsList.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            ) {
                val maxLines = 5
                ingredientsList.take(maxLines).forEach { ingredient ->
                    Text(
                        text = listOfNotNull(ingredient.name, ingredient.value, ingredient.measurement).joinToString(" ").trim(),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1
                    )
                }
                if (ingredientsList.size > maxLines) {
                    Text(
                        text = "...",
                        fontStyle = FontStyle.Italic,
                        color = Color.Gray
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Methods:",
                overflow = TextOverflow.Ellipsis,
            )

            var itemLabel = "step"

            if (recipe.methods == null || recipe.methods.size > 1) {
                itemLabel = "steps"
            }

            Text(
                text = "${recipe.methods?.size ?: 0} $itemLabel",
                fontStyle = FontStyle.Italic,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val methodsList = remember(recipe.methods) { recipe.methods ?: emptyList() }
        if (methodsList.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            ) {
                val maxLines = 5
                methodsList.take(maxLines).forEachIndexed { idx, method ->
                    val indicator = method.sortOrder ?: (idx + 1)
                    Text(
                        text = "$indicator. ${method.value}",
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1
                    )
                }
                if (methodsList.size > maxLines) {
                    Text(
                        text = "...",
                        fontStyle = FontStyle.Italic,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}


@Composable
fun FilterAndSortDialog(
    selectedIngredientNames: List<String>,
    onApply: (List<String>, String, String) -> Unit,
    selectedSortKey: String = "",
    selectedSortDirection: String = "",
    availableIngredientNames: List<String>,
    onClose: () -> Unit
) {
    val sortOptions = mapOf(
        "name" to mapOf(
            "label" to "Name",
            "directionKeys" to listOf(
                mapOf("asc" to "A to Z", "desc" to "Z to A")
            )
        ),
        "portion" to mapOf(
            "label" to "Portion",
            "directionKeys" to listOf(
                mapOf("asc" to "Small to Large", "desc" to "Large to Small")
            )
        ),
        "createdAt" to mapOf(
            "label" to "Created at",
            "directionKeys" to listOf(
                mapOf("asc" to "Oldest to Newest", "desc" to "Newest to Oldest")
            )
        ),
        "lastEditedAt" to mapOf(
            "label" to "Last edited",
            "directionKeys" to listOf(
                mapOf("asc" to "Oldest to Newest", "desc" to "Newest to Oldest")
            )
        ),
        "sortOrder" to mapOf(
            "label" to "Defined Order",
            "directionKeys" to listOf(
                mapOf("asc" to "First to Last", "desc" to "Last to First")
            )
        )
    )

    var newSelectedIngredientNames = remember { mutableStateOf(selectedIngredientNames) }
    var newSelectedSortKey = remember { mutableStateOf(selectedSortKey) }
    var newSelectedSortDirection = remember { mutableStateOf(selectedSortDirection) }

    var isSelectedSortKeyExpanded by remember { mutableStateOf(false) }
    var isSelectedSortDirectionExpanded by remember { mutableStateOf(false) }

    var isIngredientsExpanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (isIngredientsExpanded) 90f else -90f,
    )

    AlertDialog(
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
            ) {
                Column(
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Filter by ingredients:")
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Go back",
                            modifier = Modifier
                                .clickable { isIngredientsExpanded = !isIngredientsExpanded }
                                .size(25.dp, 25.dp)
                                .rotate(arrowRotation)
                        )
                    }
                    if (isIngredientsExpanded) {
                        Column (
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val rows = (availableIngredientNames.size + 2 - 1) / 2
                            for (rowIndex in 0 until rows) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    for (colIndex in 0 until 2) {
                                        val itemIndex = rowIndex * 2 + colIndex
                                        if (itemIndex < availableIngredientNames.size) {
                                            val name = availableIngredientNames[itemIndex]
                                            val isChecked = name in newSelectedIngredientNames.value
                                            var marginRight = if (colIndex == 0) 8 else 0

                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = marginRight.dp)
                                            ) {
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = { isChecked ->
                                                        if (isChecked) {
                                                            newSelectedIngredientNames.value = newSelectedIngredientNames.value.toMutableList().apply { add(name) }
                                                        } else {
                                                            val selectedIngredientNameIndex = newSelectedIngredientNames.value.indexOfFirst { it == name }
                                                            newSelectedIngredientNames.value = newSelectedIngredientNames.value.toMutableList().apply { removeAt(selectedIngredientNameIndex) }
                                                        }
                                                    }
                                                )

                                                Text(
                                                    text = name,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Column {
                    Text("Sort by:")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        var key = sortOptions[newSelectedSortKey.value]!!
                        var directionKeys = key["directionKeys"] as List<Map<String, String>>

                        Column (
                            modifier = Modifier.weight(1f)
                        ) {
                            DropdownMenuItem(
                                text = { Text(key["label"].toString()) },
                                onClick = {
                                    isSelectedSortKeyExpanded = !isSelectedSortKeyExpanded
                                }
                            )
                            DropdownMenu(
                                expanded = isSelectedSortKeyExpanded,
                                onDismissRequest = { isSelectedSortKeyExpanded = !isSelectedSortKeyExpanded }
                            ) {
                                for ((key, value) in sortOptions) {
                                    DropdownMenuItem(
                                        modifier = Modifier
                                            .background(if (key == newSelectedSortKey.value) Color.LightGray else Color.Transparent),
                                        text = { Text(value["label"].toString()) },
                                        onClick = {
                                            newSelectedSortKey.value = key.toString()
                                            isSelectedSortKeyExpanded = false
                                            directionKeys = value["directionKeys"] as List<Map<String, String>>
                                        },
                                    )
                                }
                            }
                        }
                        Column (
                            modifier = Modifier.weight(1f)
                        ) {
                            var currentDirection = directionKeys.firstOrNull()?.get(newSelectedSortDirection.value)
                            DropdownMenuItem(
                                text = { Text(currentDirection.toString()) },
                                onClick = {
                                    isSelectedSortDirectionExpanded = !isSelectedSortDirectionExpanded
                                }
                            )
                            DropdownMenu(
                                expanded = isSelectedSortDirectionExpanded,
                                onDismissRequest = { isSelectedSortDirectionExpanded = !isSelectedSortDirectionExpanded }
                            ) {
                                for (map in directionKeys) {
                                    for ((key, value) in map) {
                                        DropdownMenuItem(
                                            modifier = Modifier
                                                .background(if (key == newSelectedSortDirection.value) Color.LightGray else Color.Transparent),
                                            text = { Text(value) },
                                            onClick = {
                                                newSelectedSortDirection.value = key
                                                isSelectedSortDirectionExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        onDismissRequest = {
            onClose()
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(newSelectedIngredientNames.value, newSelectedSortKey.value, newSelectedSortDirection.value)
                }
            ) {
                Text("Apply")
            }
        },
    )
}

@Composable
fun Add() {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .border(
                width = 1.dp,
                color = Color.Black,
                shape = RoundedCornerShape(50.dp)
            )
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Add Icon",
            modifier = Modifier
                .size(45.dp)
        )
    }
}

@Composable
fun Revert() {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .border(
                width = 1.dp,
                color = Color.Black,
                shape = RoundedCornerShape(50.dp)
            )
    ) {
        Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = "Revert Icon",
            modifier = Modifier
                .size(45.dp)
        )
    }
}


@Composable
fun Save() {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .border(
                width = 1.dp,
                color = Color.Black,
                shape = RoundedCornerShape(50.dp)
            )
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = "Revert Icon",
            modifier = Modifier
                .size(45.dp)
        )
    }
}

@Composable
fun SearchInput(
    search: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = search,
        onValueChange = onValueChange,
        leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = "") },
        placeholder = { Text(text = "Search") },
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .fillMaxWidth(0.75F),
        singleLine = true,
        trailingIcon = {
            if (search.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear Search"
                    )
                }
            }
        },
    )
}

@Composable
fun Filter(
    onToggle: () -> Unit
) {
    Icon(
        imageVector = Icons.Filled.Settings,
        contentDescription = "Settings Icon",
        modifier = Modifier
            .size(45.dp)
            .clickable { onToggle() }
    )
}

@Composable
fun LayoutToggle(
    onToggle: () -> Unit,
    isSplitView: Boolean,
) {
    Icon(
        imageVector = if (isSplitView) Icons.AutoMirrored.Filled.List else Icons.Filled.Menu,
        contentDescription = "Layout Toggle Icon",
        modifier = Modifier
            .size(45.dp)
            .clickable { onToggle() }
    )
}

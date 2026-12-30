package com.example.recipe.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import com.example.recipe.data.Equipment
import com.example.recipe.data.byteArrayToBitmap
import com.example.recipe.data.Divider
import com.example.recipe.data.Image
import com.example.recipe.data.Ingredient
import com.example.recipe.data.Method
import com.example.recipe.data.Portion
import com.example.recipe.data.RecipeViewModel
import com.example.recipe.data.allImages
import java.util.UUID
import com.example.recipe.helpers.RecipeRequest
import com.example.recipe.helpers.compressBitmapForUpload
import com.example.recipe.helpers.getResizedBitmap
import com.example.recipe.helpers.rotateBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableColumn
import java.io.ByteArrayOutputStream

@Composable
fun RecipeModifyScreen(
    recipeId: String?,
    recipeViewModel: RecipeViewModel,
    onNavigateBack: () -> Unit,
) {
    val recipesUIState by recipeViewModel.uiState.collectAsState()
    val selectedRecipeDetail by recipeViewModel.selectedRecipeDetail.collectAsState()

    LaunchedEffect(recipeId) {
        recipeId?.toIntOrNull()?.takeIf { it > 0 }?.let { id ->
            recipeViewModel.loadRecipeDetail(id)
        }
    }

    val recipe = selectedRecipeDetail?.takeIf { it.id.toString() == recipeId }
        ?: recipesUIState.recipes.find { it.id.toString() == recipeId }

    var name by remember { mutableStateOf(recipe?.name ?: "") }
    var isExpandedTypeSelector by remember { mutableStateOf(false) }
    var typeSelection by remember { mutableStateOf((if (recipe?.type != "") recipe?.type else "Choose") ?: "Choose") }
    var recipeExternalUrl by remember { mutableStateOf(recipe?.url ?: "") }

    // Multi-image gallery handlers (syncs full images from detail endpoint without overwriting user edits)
    var deletedImageIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var existingImages by remember { mutableStateOf<List<Image>>(recipe?.allImages() ?: emptyList()) }
    var replacedImages by remember { mutableStateOf<Map<Int, Pair<Bitmap, ByteArray>>>(emptyMap()) }
    var newImages by remember { mutableStateOf<List<Triple<String, Bitmap, ByteArray>>>(emptyList()) }
    var selectedCoverExistingId by remember { mutableStateOf<Int?>(recipe?.allImages()?.firstOrNull()?.id) }
    var selectedCoverNewId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedRecipeDetail) {
        val detail = selectedRecipeDetail
        if (detail != null && detail.id.toString() == recipeId) {
            val fresh = detail.allImages().filterNot { it.id in deletedImageIds }
            existingImages = fresh
            if (selectedCoverExistingId == null && selectedCoverNewId == null) {
                selectedCoverExistingId = fresh.firstOrNull()?.id
            } else if (selectedCoverExistingId != null && fresh.none { it.id == selectedCoverExistingId }) {
                selectedCoverExistingId = fresh.firstOrNull()?.id
            }
        }
    }

    // portion handlers
    var isExpandedPortionSelector by remember { mutableStateOf(false) }
    var portionSelection by remember { mutableStateOf(recipe?.portion?.measurement ?: "day") }
    var placeholderPortionValue by remember {
        mutableStateOf(
            recipe?.portion?.value?.toString() ?: "1"
        )
    }

    // ingredients handlers
    var ingredients = remember { mutableStateOf<List<Ingredient>>(recipe?.ingredients ?: listOf()) }
    var showIngredientModal by remember { mutableStateOf(false) }
    val selectedIngredient = remember { mutableStateOf<Ingredient?>(null) }
    val selectedIngredientIndex = remember { mutableIntStateOf(0) }

    // methods handlers
    var methods = remember { mutableStateOf<List<Method>>(recipe?.methods ?: listOf()) }
    var showMethodModal by remember { mutableStateOf(false) }
    val selectedMethod = remember { mutableStateOf<Method?>(null) }
    val selectedMethodIndex = remember { mutableIntStateOf(0) }

    // Divider handlers
    var dividers = remember { mutableStateOf<List<Divider>>(recipe?.dividers ?: listOf()) }
    var showDividerModal by remember { mutableStateOf(false) }
    val selectedDivider = remember { mutableStateOf<Divider?>(null) }
    val selectedDividerIndex = remember { mutableIntStateOf(0) }

    // Equipment handlers
    var equipments = remember { mutableStateOf<List<Equipment>>(recipe?.equipments ?: listOf()) }
    var customEquipmentText by remember { mutableStateOf("") }

    // State for LinkIngredientsDialog
    var showLinkIngredientsDialog by remember { mutableStateOf(false) }
    var methodToLinkIngredients by remember { mutableStateOf<Method?>(null) }
    var methodToLinkIngredientsIndex by remember { mutableIntStateOf(-1) }


    BackHandler(enabled = true, onBack = {  onNavigateBack() })
    Column(
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Go back",
                modifier = Modifier
                    .clickable { onNavigateBack() }
                    .size(50.dp, 50.dp)
            )
            Button(
                onClick = {
                    val coverNewIdx = selectedCoverNewId?.let { targetId ->
                        newImages.indexOfFirst { it.first == targetId }.takeIf { it >= 0 }
                    }
                    recipeViewModel.saveRecipe(
                        recipe = RecipeRequest(
                            id = recipe?.id ?: 0,
                            name = name,
                            type = if (typeSelection == "Choose") "" else typeSelection,
                            url = recipeExternalUrl
                        ),
                        portion = Portion(
                            id = recipe?.portion?.id ?: 0,
                            value = placeholderPortionValue.toFloatOrNull() ?: 1f,
                            measurement = if (portionSelection == "Choose") "days" else portionSelection
                        ),
                        ingredients = ingredients.value,
                        methods = methods.value,
                        dividers = dividers.value,
                        equipments = equipments.value,
                        newImagesBytes = newImages.map { it.third },
                        replacedImages = replacedImages.mapValues { it.value.second },
                        deletedImageIds = deletedImageIds.toList(),
                        coverImageId = if (coverNewIdx == null) selectedCoverExistingId else null,
                        coverNewImageIndex = coverNewIdx
                    )
                    onNavigateBack()
                }
            ) {
                Text("Save")
            }
        }

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(10.dp, 0.dp),
        ) {
            MultiImageUploader(
                existingImages = existingImages,
                replacedImages = replacedImages,
                newImages = newImages,
                selectedCoverExistingId = selectedCoverExistingId,
                selectedCoverNewId = selectedCoverNewId,
                onAddNewImages = { added ->
                    newImages = newImages + added
                    if (selectedCoverExistingId == null && selectedCoverNewId == null && added.isNotEmpty()) {
                        selectedCoverNewId = added.first().first
                    }
                },
                onReplaceExistingImage = { imageId, bitmap, bytes ->
                    replacedImages = replacedImages + (imageId to (bitmap to bytes))
                },
                onReplaceNewImage = { tempId, bitmap, bytes ->
                    newImages = newImages.map { item ->
                        if (item.first == tempId) Triple(tempId, bitmap, bytes) else item
                    }
                },
                onDeleteExistingImage = { imageId ->
                    deletedImageIds = deletedImageIds + imageId
                    val remaining = existingImages.filterNot { it.id == imageId }
                    existingImages = remaining
                    replacedImages = replacedImages - imageId
                    if (selectedCoverExistingId == imageId) {
                        selectedCoverExistingId = remaining.firstOrNull()?.id
                        if (selectedCoverExistingId == null) {
                            selectedCoverNewId = newImages.firstOrNull()?.first
                        }
                    }
                },
                onDeleteNewImage = { tempId ->
                    val remaining = newImages.filterNot { it.first == tempId }
                    newImages = remaining
                    if (selectedCoverNewId == tempId) {
                        selectedCoverNewId = null
                        selectedCoverExistingId = existingImages.firstOrNull()?.id
                        if (selectedCoverExistingId == null) {
                            selectedCoverNewId = remaining.firstOrNull()?.first
                        }
                    }
                },
                onSetCoverExisting = { imageId ->
                    selectedCoverExistingId = imageId
                    selectedCoverNewId = null
                },
                onSetCoverNew = { tempId ->
                    selectedCoverNewId = tempId
                    selectedCoverExistingId = null
                }
            )
            Row {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(0.6F)
                )
                Column(
                    modifier = Modifier.padding(start = 20.dp)
                ) {
                    TextField(
                        value = placeholderPortionValue,
                        onValueChange = {
                            val filtered = it.filter { char -> char.isDigit() || char == '.' }
                            if (filtered.count { char -> char == '.' } <= 1) {
                                placeholderPortionValue = filtered
                            }
                        },
                        keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Number),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                    )

                    DropdownMenuItem(
                        text = { Text(portionSelection) },
                        onClick = { isExpandedPortionSelector = !isExpandedPortionSelector }
                    )
                    DropdownMenu(
                        expanded = isExpandedPortionSelector,
                        onDismissRequest = { isExpandedPortionSelector = !isExpandedPortionSelector }
                    ) {
                        for (portion in arrayOf("day", "portion", "gram", "kg", "bar", "item", "mL", "L")) {
                            DropdownMenuItem(
                                modifier = Modifier
                                    .background(if (portion == portionSelection) Color.LightGray else Color.Transparent),
                                text = { Text(portion) },
                                onClick = {
                                    portionSelection = portion
                                    isExpandedPortionSelector = false
                                },
                            )
                        }
                    }
                }
            }

            TextField(
                label = { Text("Original recipe URL:") },
                value = recipeExternalUrl,
                onValueChange = { recipeExternalUrl = it },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Type: ")
                DropdownMenuItem(
                    text = { Text(typeSelection) },
                    onClick = { isExpandedTypeSelector = !isExpandedTypeSelector }
                )
                DropdownMenu(
                    expanded = isExpandedTypeSelector,
                    onDismissRequest = { isExpandedTypeSelector = !isExpandedTypeSelector }
                ) {
                    for (type in arrayOf("breakfast", "lunch", "dinner", "dessert", "snack")) {
                        DropdownMenuItem(
                            modifier = Modifier
                                .background(if (type == typeSelection) Color.LightGray else Color.Transparent),
                            text = { Text(type) },
                            onClick = {
                                typeSelection = type
                                isExpandedTypeSelector = false
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // --- Equipment Section ---
            Text(
                text = "Equipment Needed (Optional)",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Text(
                text = "Tap presets or enter custom equipment (e.g. baking tray with baking paper):",
                fontSize = 12.sp,
                color = Color.Gray
            )
            Spacer(modifier = Modifier.height(8.dp))

            val commonPresetEquipment = listOf(
                "Baking tray with baking paper",
                "Baking dish",
                "Blender / Food processor",
                "Whisk",
                "Mixing bowl",
                "Frying pan",
                "Saucepan",
                "Muffin tin",
                "Rolling pin"
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                commonPresetEquipment.forEach { preset ->
                    val isSelected = equipments.value.any { it.name.equals(preset, ignoreCase = true) }
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (isSelected) {
                                equipments.value = equipments.value.filterNot { it.name.equals(preset, ignoreCase = true) }
                            } else {
                                equipments.value = equipments.value + Equipment(name = preset, sortOrder = equipments.value.size)
                            }
                        },
                        label = { Text(preset) }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                TextField(
                    value = customEquipmentText,
                    onValueChange = { customEquipmentText = it },
                    label = { Text("Add custom equipment") },
                    modifier = Modifier.weight(1f),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    )
                )
                Button(
                    onClick = {
                        if (customEquipmentText.isNotBlank()) {
                            val trimmed = customEquipmentText.trim()
                            if (equipments.value.none { it.name.equals(trimmed, ignoreCase = true) }) {
                                equipments.value = equipments.value + Equipment(name = trimmed, sortOrder = equipments.value.size)
                            }
                            customEquipmentText = ""
                        }
                    },
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text("Add")
                }
            }

            if (equipments.value.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    equipments.value.forEachIndexed { idx, eq ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Text("• ${eq.name}", modifier = Modifier.weight(1f))
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete equipment",
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable {
                                        equipments.value = equipments.value.filterIndexed { i, _ -> i != idx }
                                    }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // --- Dividers Section ---
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 20.dp)
            ) {
                Text("Recipe Sections / Dividers")
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add Divider",
                    modifier = Modifier
                        .padding(start = 20.dp)
                        .size(20.dp)
                        .clickable {
                            selectedDivider.value = null
                            showDividerModal = true
                        }
                )
            }

            ReorderableColumn(
                list = dividers.value,
                onSettle = { fromIndex, toIndex ->
                    dividers.value = dividers.value.toMutableList().apply {
                        add(toIndex, removeAt(fromIndex))
                    }.mapIndexed { index, divider -> divider.copy(sortOrder = index) }
                }
            ) { index, divider, isDragging ->
                ReorderableItem {
                    key(divider.id.toString() + divider.title + index) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    divider.title ?: "",
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            selectedDivider.value = divider
                                            selectedDividerIndex.intValue = index
                                            showDividerModal = true
                                        }
                                        .padding(end = 8.dp)
                                )
                                Row {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete Divider",
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clickable {
                                                // Preserve the divider and its ingredients before removing
                                                val removedDivider = dividers.value.getOrNull(index)
                                                val removedIngredients = removedDivider?.ingredients.orEmpty()

                                                // Move removed divider's ingredients to main ingredients list (avoid duplicates by name)
                                                if (removedIngredients.isNotEmpty()) {
                                                    val updatedMainIngredients = ingredients.value.toMutableList()
                                                    removedIngredients.forEach { ing ->
                                                        if (updatedMainIngredients.none { it.name == ing.name }) {
                                                            updatedMainIngredients.add(ing)
                                                        }
                                                    }
                                                    ingredients.value = updatedMainIngredients
                                                }

                                                // Remove the divider and reindex sortOrder
                                                val updatedDividers = dividers.value.toMutableList().apply {
                                                    removeAt(index)
                                                }.mapIndexed { idx, d -> d.copy(sortOrder = idx) }
                                                dividers.value = updatedDividers
                                            }
                                    )
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = "Reorder Divider",
                                        modifier = Modifier
                                            .padding(start = 15.dp)
                                            .draggableHandle(),
                                    )
                                }
                            }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 20.dp)
                        ) {
                            Text("Ingredients")
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add Ingredient to Divider",
                                modifier = Modifier
                                    .padding(start = 20.dp)
                                    .size(20.dp)
                                    .clickable {
                                        showIngredientModal = true
                                        selectedIngredient.value = null
                                        selectedDivider.value = divider
                                        selectedDividerIndex.intValue = index
                                    }
                            )
                        }
                        // Reorderable divider ingredients
                        val dividerIngredients = divider.ingredients.orEmpty()
                        if (dividerIngredients.isNotEmpty()) {
                            ReorderableColumn(
                                list = dividerIngredients,
                                onSettle = { fromIndex, toIndex ->
                                    val updatedDividers = dividers.value.toMutableList()
                                    val updatedIngredients = dividerIngredients.toMutableList().apply {
                                        add(toIndex, removeAt(fromIndex))
                                    }
                                    updatedDividers[index] = divider.copy(ingredients = updatedIngredients)
                                    dividers.value = updatedDividers
                                }
                            ) { ingIndex, ingredient, isDragging ->
                                ReorderableItem {
                                    key(ingredient.name + ingIndex) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f)
                                                    .clickable {
                                                    showIngredientModal = true
                                                    selectedIngredient.value = ingredient
                                                    selectedIngredientIndex.intValue = index
                                                    selectedDivider.value = divider
                                                }
                                            ) {
                                                Text(ingredient.name)
                                                Text(" - ")
                                                Text(ingredient.value.toString())
                                                Text(" ")
                                                Text(ingredient.measurement)
                                            }
                                            Row {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Delete ingredient from divider",
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .clickable {
                                                            val updatedDividers = dividers.value.toMutableList()
                                                            val updatedIngredients = dividerIngredients.toMutableList().apply {
                                                                remove(ingredient)
                                                            }
                                                            updatedDividers[index] = divider.copy(ingredients = updatedIngredients)
                                                            dividers.value = updatedDividers
                                                        }
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.DragHandle,
                                                    contentDescription = "Reorder divider ingredient",
                                                    modifier = Modifier
                                                        .padding(start = 15.dp)
                                                        .draggableHandle(),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

            if (showDividerModal) {
                AddOrEditDividerDialog(
                    divider = selectedDivider.value,
                    onConfirmation = { confirmedDivider ->
                        val currentDividers = dividers.value.toMutableList()
                        if (selectedDivider.value != null) { // Editing existing
                            currentDividers[selectedDividerIndex.intValue] = confirmedDivider.copy(
                                id = selectedDivider.value!!.id,
                                recipeId = selectedDivider.value!!.recipeId,
                                sortOrder = selectedDivider.value!!.sortOrder,
                                ingredients = selectedDivider.value!!.ingredients,
                            )
                        } else { // Adding new
                            currentDividers.add(confirmedDivider.copy(
                                id = (dividers.value.maxOfOrNull { it.id } ?: 0) + 1, // Simple local ID
                                recipeId = recipe?.id ?: 0,
                                sortOrder = dividers.value.size
                            ))
                        }
                        dividers.value = currentDividers.mapIndexed { index, d -> d.copy(sortOrder = index) }
                        selectedDivider.value = null
                        showDividerModal = false
                    },
                    onDismissRequest = {
                        selectedDivider.value = null
                        showDividerModal = false
                    },
                    dialogTitle = if (selectedDivider.value != null) "Edit Section Name" else "New Section Name"
                )
            }


            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 20.dp)
            ) {
                Text("Ingredients")
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add Icon",
                    modifier = Modifier
                        .padding(start = 20.dp)
                        .size(20.dp)
                        .clickable {
                            showIngredientModal = true
                            selectedIngredient.value = null
                            selectedDivider.value = null // Add to main list, not divider
                        }
                )
            }
            // Exclude ingredients that are part of any divider (by ID when saved, so duplicate names stay visible)
            val dividerIngredientIds = dividers.value.flatMap { it.ingredients.orEmpty() }
                .mapNotNull { it.id.takeIf { id -> id > 0 } }
                .toSet()
            val dividerIngredientRefs = dividers.value.flatMap { it.ingredients.orEmpty() }.toSet()
            val mainIngredients = ingredients.value.filterNot { ing ->
                (ing.id > 0 && ing.id in dividerIngredientIds) || (ing.id == 0 && dividerIngredientRefs.any { it === ing })
            }
            ReorderableColumn(
                list = mainIngredients,
                onSettle = { fromIndex, toIndex ->
                    ingredients.value = ingredients.value.toMutableList().apply {
                        add(toIndex, removeAt(fromIndex))
                    }
                }
            ) { index, ingredient, isDragging ->
                ReorderableItem {
                    key(ingredient.id.toString() + ingredient.name + index) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                                    .clickable {
                                        showIngredientModal = true
                                        selectedIngredient.value = ingredient
                                        selectedIngredientIndex.intValue = index
                                        selectedDivider.value = null // Editing main ingredient
                                    }
                            ) {
                                Text(
                                    text = "${ingredient.name} - ${ingredient.value} ${ingredient.measurement}",
                                    softWrap = true
                                )
                            }
                            Row {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete ingredient button",
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clickable {
                                            ingredients.value = ingredients.value
                                                .toMutableList()
                                                .apply {
                                                    remove(ingredient)
                                                }
                                            methods.value = methods.value.map { method ->
                                                val updatedLinkedIngredients = method.ingredients?.filter { it.name != ingredient.name }
                                                method.copy(ingredients = updatedLinkedIngredients)
                                            }
                                        }
                                )
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Reorder ingredient button",
                                    modifier = Modifier
                                        .padding(start = 15.dp)
                                        .draggableHandle(),
                                )
                            }
                        }
                    }
                }
            }


            if (showIngredientModal) {
                AddOrEditIngredient(
                    ingredient = selectedIngredient.value,
                    onConfirmation = { confirmedIngredient ->
                        val oldIngredientName = selectedIngredient.value?.name
                        if (selectedDivider.value != null) {
                            // Add to divider
                            val dividerIdx = selectedDividerIndex.intValue
                            val updatedDividers = dividers.value.toMutableList()
                            if (selectedIngredient.value != null) {
                                // Edit existing ingredient in divider
                                val updatedIngredients = updatedDividers[dividerIdx].ingredients?.toMutableList().apply {
                                    this?.set(selectedIngredientIndex.intValue, confirmedIngredient)
                                }
                                updatedDividers[dividerIdx] = updatedDividers[dividerIdx].copy(ingredients = updatedIngredients)
                            } else {
                                // Add new ingredient to divider
                                val currentIngredients = updatedDividers[dividerIdx].ingredients ?: emptyList()
                                val updatedIngredients = currentIngredients.toMutableList().apply {
                                    add(confirmedIngredient)
                                }
                                updatedDividers[dividerIdx] = updatedDividers[dividerIdx].copy(ingredients = updatedIngredients)
                            }
                            dividers.value = updatedDividers
                        } else {
                            // Add to main ingredient list
                            if (selectedIngredient.value != null) {
                                ingredients.value = ingredients.value.toMutableList().apply {
                                    this[selectedIngredientIndex.intValue] = confirmedIngredient
                                }
                                if (oldIngredientName != null && oldIngredientName != confirmedIngredient.name) {
                                    methods.value = methods.value.map { method ->
                                        val updatedLinkedIngredients = method.ingredients?.map {
                                            if (it.name == oldIngredientName) confirmedIngredient else it
                                        }
                                        method.copy(ingredients = updatedLinkedIngredients)
                                    }
                                }
                            } else {
                                ingredients.value = ingredients.value.toMutableList().apply {
                                    add(confirmedIngredient)
                                }
                            }
                        }
                        selectedIngredient.value = null
                        showIngredientModal = false
                        selectedDivider.value = null
                    },
                    onDismissRequest = {
                        showIngredientModal = false
                        selectedDivider.value = null
                    },
                    dialogTitle = if (selectedIngredient.value != null) "Edit ingredient" else "New ingredient"
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 20.dp)
            ) {
                Text("Methods")
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add Icon",
                    modifier = Modifier
                        .padding(start = 20.dp)
                        .size(20.dp)
                        .clickable {
                            showMethodModal = true
                            selectedMethod.value = null
                        }
                )
            }

            ReorderableColumn(
                list = methods.value,
                onSettle = { fromIndex, toIndex ->
                    methods.value = methods.value.toMutableList().apply {
                        add(toIndex, removeAt(fromIndex))
                    }
                }
            ) { index, method, isDragging ->
                ReorderableItem {
                    key(method.id.toString() + index) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val methodDisplayNumber = (method.sortOrder ?: (index + 1)).toString()
                                Text(
                                    "$methodDisplayNumber. ${method.value}",
                                    modifier = Modifier
                                        .clickable {
                                            showMethodModal = true
                                            selectedMethod.value = method
                                            selectedMethodIndex.intValue = index
                                        }
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Link,
                                        contentDescription = "Link Ingredients",
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clickable {
                                                methodToLinkIngredients = method
                                                methodToLinkIngredientsIndex = index
                                                showLinkIngredientsDialog = true
                                            }
                                            .padding(end = 10.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete method button",
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clickable {
                                                methods.value = methods.value
                                                    .toMutableList()
                                                    .apply {
                                                        remove(method)
                                                    }
                                            }
                                    )
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = "Reorder method button",
                                        modifier = Modifier
                                            .padding(start = 10.dp)
                                            .draggableHandle(),
                                    )
                                }
                            }
                            if (method.ingredients?.isNotEmpty() == true) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 24.dp, end = 8.dp, bottom = 4.dp)
                            ) {
                                method.ingredients?.forEach { linkedIngredient ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "• ${linkedIngredient.name}" + (if (linkedIngredient.value.toFloat() >  0) " (${linkedIngredient.value} ${linkedIngredient.measurement})" else ""),
                                            modifier = Modifier.weight(1f).padding(end = 4.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.LinkOff,
                                            contentDescription = "Unlink ${linkedIngredient.name}",
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clickable {
                                                    val currentMethods = methods.value.toMutableList()
                                                    val methodToUpdate = currentMethods[index]
                                                    val updatedIngredientsForMethod = methodToUpdate.ingredients?.filterNot { it.name == linkedIngredient.name }

                                                    currentMethods[index] = methodToUpdate.copy(ingredients = updatedIngredientsForMethod)
                                                    methods.value = currentMethods
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showMethodModal) {
                AddOrEditMethodStep(
                    method = selectedMethod.value,
                    onConfirmation = { confirmedMethod ->
                        if (selectedMethod.value != null) {
                            methods.value = methods.value.toMutableList().apply {
                                val originalMethod = this[selectedMethodIndex.intValue]
                                this[selectedMethodIndex.intValue] = confirmedMethod.copy(ingredients = originalMethod.ingredients)
                            }
                        } else {
                            val newMethodWithOrder = confirmedMethod.copy(
                                sortOrder = methods.value.size + 1,
                                ingredients = emptyList()
                            )
                            methods.value = methods.value.toMutableList().apply {
                                add(newMethodWithOrder)
                            }
                        }
                        selectedMethod.value = null
                        showMethodModal = false
                    },
                    onDismissRequest = { showMethodModal = false },
                    dialogTitle = if (selectedMethod.value != null) "Edit method step" else "New method step"
                )
            }

            if (showLinkIngredientsDialog && methodToLinkIngredients != null) {
                LinkIngredientsDialog(
                    allIngredients = ingredients.value,
                    currentlyLinkedIngredientNames = methodToLinkIngredients?.ingredients?.map { it.name } ?: emptyList(),
                    onDismissRequest = {
                        showLinkIngredientsDialog = false
                        methodToLinkIngredients = null
                        methodToLinkIngredientsIndex = -1
                                     },
                    onConfirm = { updatedLinkedIngredientNames ->
                        if (methodToLinkIngredientsIndex != -1) {
                            val updatedLinkedIngredients = ingredients.value.filter { ingredient ->
                                ingredient.name in updatedLinkedIngredientNames
                            }
                            methods.value = methods.value.toMutableList().apply {
                                val currentMethod = this[methodToLinkIngredientsIndex]
                                this[methodToLinkIngredientsIndex] = currentMethod.copy(ingredients = updatedLinkedIngredients)
                            }
                        }
                        showLinkIngredientsDialog = false
                        methodToLinkIngredients = null
                        methodToLinkIngredientsIndex = -1
                    }
                )
            }
        }
    }
}
}

@Composable
fun MultiImageUploader(
    existingImages: List<Image>,
    replacedImages: Map<Int, Pair<Bitmap, ByteArray>>,
    newImages: List<Triple<String, Bitmap, ByteArray>>,
    selectedCoverExistingId: Int?,
    selectedCoverNewId: String?,
    onAddNewImages: (List<Triple<String, Bitmap, ByteArray>>) -> Unit,
    onReplaceExistingImage: (Int, Bitmap, ByteArray) -> Unit,
    onReplaceNewImage: (String, Bitmap, ByteArray) -> Unit,
    onDeleteExistingImage: (Int) -> Unit,
    onDeleteNewImage: (String) -> Unit,
    onSetCoverExisting: (Int) -> Unit,
    onSetCoverNew: (String) -> Unit
) {
    val context = LocalContext.current
    var tempPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var imageError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val clipboardManager = LocalClipboardManager.current

    val processUris: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            imageError = null
            scope.launch(Dispatchers.IO) {
                val added = uris.mapNotNull { uri ->
                    val resizedBitmap = getResizedBitmap(context, uri, 1024, 1024)
                    if (resizedBitmap != null) {
                        val jpegBytes = compressBitmapForUpload(resizedBitmap, maxDimension = 1024, quality = 85)
                        Triple(UUID.randomUUID().toString(), resizedBitmap, jpegBytes)
                    } else {
                        null
                    }
                }
                withContext(Dispatchers.Main) {
                    if (added.isNotEmpty()) {
                        onAddNewImages(added)
                    } else {
                        imageError = "Failed to load selected image(s)."
                    }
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
                processUris(listOf(uri))
            } else {
                imageError = "Captured photo file could not be found."
            }
        }
    }

    val launchCamera = {
        try {
            imageError = null
            val tempFile = File.createTempFile("recipe_modify_", ".jpg", context.cacheDir).apply {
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
            imageError = "Could not open camera: ${e.message}"
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            launchCamera()
        } else {
            imageError = "Camera permission is required to take a photo."
        }
    }

    val pickImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents(),
        onResult = { uris: List<Uri> ->
            if (uris.isNotEmpty()) {
                processUris(uris)
            }
        }
    )

    val totalCount = existingImages.size + newImages.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (imageError != null) {
            Text(
                text = imageError!!,
                color = Color.Red,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        if (totalCount == 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.LightGray.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Text("No images selected", color = Color.Gray)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                existingImages.forEach { img ->
                    val isCover = selectedCoverNewId == null && selectedCoverExistingId == img.id
                    val displayBitmap = replacedImages[img.id]?.first ?: remember(img.url) {
                        runCatching {
                            val decoded = Base64.decode(img.url, Base64.DEFAULT)
                            byteArrayToBitmap(decoded)
                        }.getOrNull()
                    }
                    GalleryEditCard(
                        bitmap = displayBitmap,
                        isCover = isCover,
                        onSetCover = { onSetCoverExisting(img.id) },
                        onRotate = {
                            if (displayBitmap != null) {
                                scope.launch(Dispatchers.IO) {
                                    val rotated = rotateBitmap(displayBitmap, 90f)
                                    val jpegBytes = compressBitmapForUpload(rotated, maxDimension = 1024, quality = 85)
                                    withContext(Dispatchers.Main) {
                                        onReplaceExistingImage(img.id, rotated, jpegBytes)
                                    }
                                }
                            }
                        },
                        onDelete = { onDeleteExistingImage(img.id) }
                    )
                }

                newImages.forEach { (tempId, bmp, _) ->
                    val isCover = selectedCoverNewId == tempId
                    GalleryEditCard(
                        bitmap = bmp,
                        isCover = isCover,
                        onSetCover = { onSetCoverNew(tempId) },
                        onRotate = {
                            scope.launch(Dispatchers.IO) {
                                val rotated = rotateBitmap(bmp, 90f)
                                val jpegBytes = compressBitmapForUpload(rotated, maxDimension = 1024, quality = 85)
                                withContext(Dispatchers.Main) {
                                    onReplaceNewImage(tempId, rotated, jpegBytes)
                                }
                            }
                        },
                        onDelete = { onDeleteNewImage(tempId) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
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
                }
            ) {
                Text(if (totalCount == 0) "Take Photo" else "Add Photo")
            }

            Button(
                onClick = {
                    pickImagesLauncher.launch("image/*")
                }
            ) {
                Text("Gallery")
            }

            Button(
                onClick = {
                    val clipData = clipboardManager.getClip()
                    val uri = if (clipData != null && clipData.clipData.itemCount > 0) {
                        clipData.clipData.getItemAt(0).uri
                    } else {
                        null
                    }
                    if (uri != null) {
                        processUris(listOf(uri))
                    } else {
                        imageError = "No image found in clipboard."
                    }
                }
            ) {
                Text("Paste")
            }
        }
    }
}

@Composable
private fun GalleryEditCard(
    bitmap: Bitmap?,
    isCover: Boolean,
    onSetCover: () -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.width(156.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.LightGray.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Recipe gallery image",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                if (isCover) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Cover", color = Color.White, fontSize = 10.sp)
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(26.dp)
                        .padding(2.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete image",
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
                IconButton(onClick = onSetCover, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (isCover) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (isCover) "Cover photo" else "Set as cover",
                        tint = if (isCover) Color(0xFFFFB300) else Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onRotate, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                        contentDescription = "Rotate image 90 degrees",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}


@Composable
fun AddOrEditIngredient(
    ingredient: Ingredient?,
    onDismissRequest: () -> Unit,
    onConfirmation: (ingredient: Ingredient) -> Unit,
    dialogTitle: String,
) {
    var name by remember(ingredient) { mutableStateOf(ingredient?.name ?: "") }
    var amount by remember(ingredient) { mutableStateOf(ingredient?.value?.toString() ?: "1") }
    var measurement by remember(ingredient) { mutableStateOf(ingredient?.measurement ?: "item") }
    var isExpandedIngredientPortionSelector by remember { mutableStateOf(false) }

    AlertDialog(
        title = { Text(text = dialogTitle) },
        text = {
            Column {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Ingredient Name") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                )
                Row (
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Box(
                        Modifier.width(100.dp)
                    ) {
                        TextField(
                            value = amount,
                            onValueChange = { currentAmount ->
                                val filtered = currentAmount.filter { it.isDigit() || it == '.' }
                                if (filtered.count { it == '.' } <= 1) {
                                    amount = filtered
                                }
                            },
                            label = { Text("Amount") },
                            keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Number),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                            ),
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(measurement) },
                        onClick = { isExpandedIngredientPortionSelector = !isExpandedIngredientPortionSelector }
                    )
                    DropdownMenu(
                        expanded = isExpandedIngredientPortionSelector,
                        onDismissRequest = { isExpandedIngredientPortionSelector = false }
                    ) {
                        for (portionOption in arrayOf(
                            "bottle", "can", "item", "g", "kg", "mL", "L", "tbsp", "tsp", "cup", "to taste"
                        )) {
                            DropdownMenuItem(
                                text = { Text(portionOption) },
                                onClick = {
                                    measurement = portionOption
                                    isExpandedIngredientPortionSelector = false
                                }
                            )
                        }
                    }
                }
            }
        },
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                onClick = {
                    val finalAmount = amount.toFloatOrNull() ?: 1f
                    val confirmedIngredient = Ingredient(
                        id = ingredient?.id ?: 0,
                        name = name.trim(),
                        value = finalAmount,
                        measurement = measurement,
                        sortOrder = ingredient?.sortOrder ?: 0
                    )
                    if (confirmedIngredient.name.isNotBlank()) {
                        onConfirmation(confirmedIngredient)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun AddOrEditMethodStep(
    method: Method?,
    onDismissRequest: () -> Unit,
    onConfirmation: (method: Method) -> Unit,
    dialogTitle: String,
) {
    var value by remember(method) { mutableStateOf(method?.value ?: "") }

    AlertDialog(
        title = { Text(text = dialogTitle) },
        text = {
            Column {
                TextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Method Description") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                onClick = {
                    val updatedMethod = method?.copy(
                        value = value.trim()
                    ) ?: Method(
                        id = 0,
                        value = value.trim(),
                        sortOrder = 0,
                        ingredients = emptyList()
                    )
                    if (updatedMethod.value.isNotBlank()) {
                        onConfirmation(updatedMethod)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun AddOrEditDividerDialog(
    divider: Divider?,
    onDismissRequest: () -> Unit,
    onConfirmation: (divider: Divider) -> Unit,
    dialogTitle: String
) {
    var name by remember(divider) { mutableStateOf(divider?.title ?: "") }

    AlertDialog(
        title = { Text(text = dialogTitle) },
        text = {
            Column {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Section Name") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                onClick = {
                    val confirmedDivider = divider?.copy(
                        title = name.trim()
                    ) ?: Divider(
                        id = 0,
                        title = name.trim(),
                        recipeId = 0,
                        sortOrder = 0,
                        ingredients = emptyList(),
                    )
                    if (confirmedDivider.title.isNotBlank()) {
                        onConfirmation(confirmedDivider)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun LinkIngredientsDialog(
    allIngredients: List<Ingredient>,
    currentlyLinkedIngredientNames: List<String>,
    onDismissRequest: () -> Unit,
    onConfirm: (updatedLinkedIngredientNames: List<String>) -> Unit
) {
    val tempSelectedIngredientNames = remember { mutableStateOf(currentlyLinkedIngredientNames.toMutableSet()) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Link Ingredients to Method") },
        text = {
            if (allIngredients.isEmpty()) {
                Text("No ingredients available in the recipe to link.")
            } else {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .fillMaxHeight(0.7f)
                ) {
                    allIngredients.chunked(2).forEach { rowIngredients ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowIngredients.forEach { ingredient ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            val currentSet = tempSelectedIngredientNames.value.toMutableSet()
                                            if (ingredient.name in currentSet) {
                                                currentSet.remove(ingredient.name)
                                            } else {
                                                currentSet.add(ingredient.name)
                                            }
                                            tempSelectedIngredientNames.value = currentSet
                                        }
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                ) {
                                    Checkbox(
                                        checked = ingredient.name in tempSelectedIngredientNames.value,
                                        onCheckedChange = { isChecked ->
                                            val currentSet = tempSelectedIngredientNames.value.toMutableSet()
                                            if (isChecked) {
                                                currentSet.add(ingredient.name)
                                            } else {
                                                currentSet.remove(ingredient.name)
                                            }
                                            tempSelectedIngredientNames.value = currentSet
                                        }
                                    )
                                    Text(
                                        text = ingredient.name,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                            if (rowIngredients.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(tempSelectedIngredientNames.value.toList()) }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        }
    )
}

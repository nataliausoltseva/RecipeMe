package com.example.recipe.screens

import android.app.Activity
import android.util.Base64
import android.util.Patterns
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.recipe.data.Image as RecipeImage
import com.example.recipe.data.Recipe
import com.example.recipe.data.RecipeViewModel
import com.example.recipe.data.allImages
import com.example.recipe.data.byteArrayToBitmap


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeViewScreen(
    itemId: String?,
    recipeViewModel: RecipeViewModel,
    onNavigateBack: () -> Unit,
    onNavigateRecipeEdit: (id: String) -> Unit,
) {
    val recipesUIState by recipeViewModel.uiState.collectAsState()
    val selectedRecipeDetail by recipeViewModel.selectedRecipeDetail.collectAsState()
    val showDeleteModal = remember { mutableStateOf(false) }
    val isDeleting = remember { mutableStateOf(false) }

    val showFullImage = remember { mutableStateOf(false) }
    var fullImageInitialPage by remember { mutableIntStateOf(0) }

    LaunchedEffect(itemId) {
        itemId?.toIntOrNull()?.let { id ->
            if (id > 0) {
                recipeViewModel.loadRecipeDetail(id)
            }
        }
    }

    val recipe = selectedRecipeDetail?.takeIf { it.id.toString() == itemId }
        ?: recipesUIState.recipes.find { it.id.toString() == itemId }

    val context = LocalContext.current
    val activity = context as? Activity

    LaunchedEffect(recipesUIState.isCookingModeOn) {
        activity?.window?.let { window ->
            if (recipesUIState.isCookingModeOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    if (recipe == null) {
        LaunchedEffect(itemId) {
            if (!isDeleting.value) {
                onNavigateBack()
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Go back",
                modifier = Modifier
                    .clickable {
                        if (showFullImage.value) {
                            showFullImage.value = false
                        } else {
                            onNavigateBack()
                        }
                    }
                    .size(50.dp, 50.dp)
            )

            if (!showFullImage.value) {
                Text(
                    text = recipe.name,
                    fontWeight = FontWeight.Bold,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Row {
                    val tooltipState = rememberTooltipState()
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                        tooltip = {
                            PlainTooltip {
                                Text("Cooking mode is " + if (recipesUIState.isCookingModeOn) "on" else "off")
                            }
                        },
                        state = tooltipState
                    ) {
                        Icon(
                            imageVector = if (recipesUIState.isCookingModeOn) Icons.Filled.Lightbulb else Icons.Outlined.Lightbulb,
                            contentDescription = if (recipesUIState.isCookingModeOn) "Disable Cooking Mode" else "Enable Cooking Mode",
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(30.dp, 30.dp)
                                .clickable { recipeViewModel.onCookingModeToggle() }
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit button",
                        modifier = Modifier
                            .clickable { onNavigateRecipeEdit(recipe.id.toString()) }
                            .padding(end = 10.dp)
                            .size(30.dp, 30.dp)
                    )
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete button",
                        modifier = Modifier
                            .clickable { showDeleteModal.value = true }
                            .padding(end = 10.dp)
                            .size(30.dp, 30.dp)
                    )
                }
            }
        }

        val recipeImages = recipe.allImages()
        if (showFullImage.value && recipeImages.isNotEmpty()) {
            FullImageGallery(
                images = recipeImages,
                initialPage = fullImageInitialPage.coerceIn(0, recipeImages.lastIndex)
            )
        } else {
            Recipe(
                recipe = recipe,
                onImageClick = { pageIndex ->
                    fullImageInitialPage = pageIndex
                    showFullImage.value = true
                }
            )
        }

        if (showDeleteModal.value) {
            AlertDialog(
                text = {
                    Text(
                        text = "Are you sure you want to delete this recipe?",
                        textAlign = TextAlign.Center,
                        fontSize = 16.sp
                    )
               },
                onDismissRequest = {
                    showDeleteModal.value = false
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            isDeleting.value = true
                            showDeleteModal.value = false
                            recipeViewModel.onDeleteRecipe(recipe)
                            onNavigateBack()
                        }
                    ) {
                        Text("Delete", color = Color.Red)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showDeleteModal.value = false }
                    ) {
                        Text("Cancel")
                    }
                },
            )
        }

    }
}

@Composable
fun Recipe(
    recipe: Recipe,
    onImageClick: (Int) -> Unit
) {
    val scrollState = rememberScrollState()
    val checkedIngredients = remember { mutableStateListOf<String>() }
    val checkedMethods = remember { mutableStateListOf<Int>() }
    val images = recipe.allImages()

    Column(
        modifier = Modifier
            .padding(10.dp)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (images.isNotEmpty()) {
            val pagerState = rememberPagerState(pageCount = { images.size })
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val img = images[page]
                        val bitmap = remember(img.url) {
                            runCatching {
                                val decodedBytes = Base64.decode(img.url, Base64.DEFAULT)
                                byteArrayToBitmap(decodedBytes)
                            }.getOrNull()
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "${recipe.name} image ${page + 1}",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable { onImageClick(page) },
                                contentScale = ContentScale.Fit
                            )
                        }
                    }

                    if (images.size > 1) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${images.size}",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (images.size > 1) {
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(images.size) { index ->
                            val isSelected = pagerState.currentPage == index
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 8.dp else 6.dp)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray,
                                        CircleShape
                                    )
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row {
                Text(
                    text = recipe.name,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    overflow = TextOverflow.Ellipsis
                )

                if (recipe.portion != null) {
                    Text(
                        text = "(${recipe.portion.value} ${recipe.portion.measurement})",
                        modifier = Modifier.padding(start = 5.dp),
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (recipe.type.isNotEmpty()) {
                Text(
                    text = recipe.type,
                    fontStyle = FontStyle.Italic,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (recipe.portion?.value != null) {
            val portionValue = if (recipe.portion.value % 1 == 0f) recipe.portion.value.toUInt() else recipe.portion.value
            val portionLabel = if (recipe.portion.value >= 2.0) recipe.portion.measurement + "s" else recipe.portion.measurement
            Text(
                text = "$portionValue $portionLabel",
                modifier = Modifier.padding(top = 20.dp)
            )
        }

        val equipmentsList = recipe.equipments.orEmpty()
        if (equipmentsList.isNotEmpty()) {
            val checkedEquipments = remember { mutableStateListOf<String>() }
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = "Equipment Needed",
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Equipment Needed",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    equipmentsList.forEach { eq ->
                        val isChecked = eq.name in checkedEquipments
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isChecked) checkedEquipments.remove(eq.name)
                                    else checkedEquipments.add(eq.name)
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (checked) checkedEquipments.add(eq.name)
                                    else checkedEquipments.remove(eq.name)
                                }
                            )
                            Text(
                                text = eq.name,
                                textDecoration = if (isChecked) TextDecoration.LineThrough else null,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        val allDividerIngredientIds = recipe.dividers?.flatMap {
            it.ingredients?.mapNotNull { ing -> ing.id.takeIf { id -> id > 0 } } ?: emptyList()
        }?.toSet() ?: emptySet()

        if (!recipe.dividers.isNullOrEmpty()) {
            recipe.dividers.forEach { divider ->
                Text(
                    text = divider.title,
                    modifier = Modifier.padding(top = 20.dp, bottom = 5.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (!divider.ingredients.isNullOrEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        divider.ingredients!!.forEach { item ->
                            val isChecked = item.name in checkedIngredients
                            val textDecoration = if (isChecked) TextDecoration.LineThrough else null
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isChecked) {
                                            checkedIngredients.remove(item.name)
                                        } else {
                                            checkedIngredients.add(item.name)
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = item.name,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    softWrap = true,
                                    textDecoration = textDecoration
                                )
                                Text(
                                    text = "${formatIngredientValue(item.value)} ${item.measurement}",
                                    textAlign = TextAlign.End,
                                    textDecoration = textDecoration
                                )
                            }
                        }
                    }
                }
            }
        }

        val mainIngredientsToDisplay = recipe.ingredients?.filterNot {
            it.id > 0 && it.id in allDividerIngredientIds
        }
        if (!mainIngredientsToDisplay.isNullOrEmpty()) {
            val hasDividers = !recipe.dividers.isNullOrEmpty()
            Text(
                text = if (hasDividers) "Other Ingredients:" else "Ingredients:",
                modifier = Modifier.padding(top = 20.dp),
                fontWeight = FontWeight.Bold
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                mainIngredientsToDisplay.forEach { item ->
                    val isChecked = item.name in checkedIngredients
                    val textDecoration = if (isChecked) TextDecoration.LineThrough else null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isChecked) {
                                    checkedIngredients.remove(item.name)
                                } else {
                                    checkedIngredients.add(item.name)
                                }
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = item.name,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            softWrap = true,
                            textDecoration = textDecoration
                        )
                        Text(
                            text = "${formatIngredientValue(item.value)} ${item.measurement}",
                            textAlign = TextAlign.End,
                            textDecoration = textDecoration
                        )
                    }
                }
            }
        }

        if (!recipe.methods.isNullOrEmpty()) {
            Text(
                text = "Methods:",
                modifier = Modifier.padding(top = 20.dp),
                fontWeight = FontWeight.Bold // Added for consistency
            )

            recipe.methods.forEachIndexed { index, method ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    val isMethodChecked = index in checkedMethods
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isMethodChecked) {
                                    checkedMethods.remove(index)
                                } else {
                                    checkedMethods.add(index)
                                    // Keep existing logic for checking parent method checks related ingredients
                                    method.ingredients?.mapNotNull { recipe.ingredients?.find{ mainIng -> mainIng.name == it.name }?.name }?.let { names ->
                                        checkedIngredients.addAll(names.filterNot { it in checkedIngredients })
                                    }
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (isMethodChecked) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Checked",
                                tint = Color.Green,
                                modifier = Modifier.size(24.dp).padding(end = 8.dp)
                            )
                        } else {
                            val indicator = method.sortOrder ?: (index + 1)
                            Text(
                                text = "$indicator. ",
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        Text(
                            text = method.value,
                            textDecoration = if (isMethodChecked) TextDecoration.LineThrough else null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!method.ingredients.isNullOrEmpty()) {
                        Column(modifier = Modifier.padding(start = 28.dp, top = 4.dp, bottom = 4.dp)) {
                            method.ingredients?.forEach { ingredientInfo ->
                                val linkedIngredient = recipe.ingredients?.find { it.name == ingredientInfo.name }
                                if (linkedIngredient != null && !(linkedIngredient.id > 0 && linkedIngredient.id in allDividerIngredientIds)) { // Filtered here
                                    val isIngredientChecked =  linkedIngredient.name in checkedIngredients
                                    val ingredientTextDecoration = if (isIngredientChecked) TextDecoration.LineThrough else null
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp)
                                            .clickable {
                                                if (isIngredientChecked) {
                                                    checkedIngredients.remove(linkedIngredient.name)
                                                    // If unchecking an ingredient unchecks the parent method step:
                                                    // checkedMethods.remove(index) // This behavior can be complex
                                                } else {
                                                    checkedIngredients.add(linkedIngredient.name)
                                                }
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "• ${linkedIngredient.name}",
                                            modifier = Modifier.weight(1f),
                                            textDecoration = ingredientTextDecoration,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = "${formatIngredientValue(linkedIngredient.value)} ${linkedIngredient.measurement}",
                                            textDecoration = ingredientTextDecoration,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // --- END MODIFIED MAIN METHODS SECTION ---


        if (recipe.url.isNotEmpty()) {
            val uriHandler = LocalUriHandler.current
            val isValidUrl = Patterns.WEB_URL.matcher(recipe.url).matches()

            Column(modifier = Modifier.padding(top = 20.dp)) {
                Text("Original recipe URL:")
                Text(
                    text = if (isValidUrl) recipe.url else recipe.url + " (invalid URL)",
                    modifier = Modifier.clickable(enabled = isValidUrl) { uriHandler.openUri(recipe.url) },
                    color = if (isValidUrl) Color.Blue else Color.Gray
                )
            }
        }
    }
}

private fun formatIngredientValue(value: Number): String {
    val f = value.toFloat()
    return if (f % 1f == 0f) {
        f.toInt().toString()
    } else {
        String.format(java.util.Locale.US, "%.2f", f).trimEnd('0').trimEnd('.')
    }
}

@Composable
fun FullImageGallery(
    images: List<RecipeImage>,
    initialPage: Int = 0
) {
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { images.size }
    )
    var currentScale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(pagerState.currentPage) {
        currentScale = 1f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentScale <= 1.01f,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val img = images[page]
            var scale by remember(img.id, page) { mutableFloatStateOf(1f) }
            var offset by remember(img.id, page) { mutableStateOf(Offset.Zero) }

            val bitmap = remember(img.url) {
                runCatching {
                    val decodedBytes = Base64.decode(img.url, Base64.DEFAULT)
                    byteArrayToBitmap(decodedBytes)
                }.getOrNull()
            }

            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage != page) {
                    scale = 1f
                    offset = Offset.Zero
                }
            }

            if (bitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(img.id, page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 3f)
                                val maxOffsetX = (newScale - 1f) * size.width / 2f
                                val maxOffsetY = (newScale - 1f) * size.height / 2f
                                val newOffset = offset + pan
                                val coercedOffset = Offset(
                                    x = newOffset.x.coerceIn(-maxOffsetX, maxOffsetX),
                                    y = newOffset.y.coerceIn(-maxOffsetY, maxOffsetY)
                                )
                                offset = if (newScale == 1f) Offset.Zero else coercedOffset
                                scale = newScale
                                if (pagerState.currentPage == page) {
                                    currentScale = newScale
                                }
                            }
                        }
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Full-size image ${page + 1}",
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            }
        }

        if (images.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    fontSize = 14.sp
                )
            }
        }
    }
}

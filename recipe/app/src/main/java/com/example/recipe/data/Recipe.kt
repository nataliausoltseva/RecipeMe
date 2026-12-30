package com.example.recipe.data

data class Recipe(
    val id: Int,
    val name: String,
    val portion: Portion?,
    val ingredients: List<Ingredient>?,
    val methods: List<Method>?,
    val createdAt: String,
    val lastEditedAt: String,
    val image: Image?,
    val type: String,
    val sortOrder: Int,
    val url: String,
    val dividers: List<Divider>?,
    val equipments: List<Equipment>? = null,
    val images: List<Image>? = null
)

fun Recipe.allImages(): List<Image> {
    return if (!images.isNullOrEmpty()) images else listOfNotNull(image)
}

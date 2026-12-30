package com.example.recipe.data

data class Image(
    val id: Int,
    val url: String,
    val filename: String? = null,
    val sortOrder: Int = 0
)

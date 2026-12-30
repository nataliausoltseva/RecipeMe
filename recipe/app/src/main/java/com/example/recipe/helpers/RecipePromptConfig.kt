package com.example.recipe.helpers

import android.content.Context

enum class RecipeSourcePreset(val label: String, val guidance: String) {
    AUTO(
        label = "Auto",
        guidance = "Handle recipes from websites, blogs, magazines, journals, cookbooks, or typed notes. Adapt to whatever headings or layout are present."
    ),
    JOURNAL_COOKBOOK(
        label = "Journal / Book",
        guidance = "The text comes from a printed journal, magazine, or cookbook photo (possibly two columns or OCR with minor typos). Read columns logically, ignore editorial intros, author bios, serving suggestions, and page numbers, and group sub-recipes (e.g. 'For the sauce', 'To serve') into dividers."
    ),
    WEBSITE_BLOG(
        label = "Website / Blog",
        guidance = "The text was copied or captured from a recipe website or blog. Strip stories, 'Jump to Recipe', ads, ratings, nutrition tables, print/share buttons, checkboxes (▢), and prep/cook/total time blurbs. Preserve the source URL if present."
    ),
    HANDWRITTEN_NOTES(
        label = "Notes / Shorthand",
        guidance = "The text may be informal or handwritten shorthand without clear section headers. Expand abbreviations such as c. (cup), T. (tbsp), t. (tsp), oz, lb, pkg, and extract ingredients even if they appear inline inside method steps."
    )
}

enum class UnitPreference(val label: String, val guidance: String) {
    KEEP_ORIGINAL(
        label = "Keep original",
        guidance = "Keep the original numeric quantities and convert only unit names into the allowed short forms."
    ),
    PREFER_METRIC(
        label = "Metric (g, mL)",
        guidance = "When practical, convert weight/volume measurements (oz, lb, cups, fl oz) to metric units (g, kg, mL, L) rounded neatly."
    ),
    PREFER_CUPS_SPOONS(
        label = "Cups & Spoons",
        guidance = "When practical, keep or convert volume measurements to cup, tbsp, and tsp."
    )
}

data class RecipePromptConfig(
    val preset: RecipeSourcePreset = RecipeSourcePreset.AUTO,
    val unitPreference: UnitPreference = UnitPreference.KEEP_ORIGINAL,
    val extractDividers: Boolean = true,
    val detectEquipment: Boolean = true,
    val ignoreNonRecipeText: Boolean = true,
    val customInstructions: String = "",
    val customPromptTemplate: String = ""
)

const val DEFAULT_PROMPT_TEMPLATE: String = """You are an expert recipe parser. Convert the recipe text below into a single valid JSON object.

Instructions:
{{INSTRUCTIONS}}

JSON format (return ONLY valid JSON, no commentary or markdown):
{{SCHEMA}}

Recipe text:
\"\"\"
{{RECIPE_TEXT}}
\"\"\"

JSON output:"""

const val COMPACT_RECIPE_SCHEMA: String = """{
  "title": "string",
  "url": "string or empty",
  "portion": { "value": 4, "measurement": "portion" },
  "ingredients": [
    { "name": "string", "value": 1, "measurement": "bottle|can|item|g|kg|mL|L|tbsp|tsp|cup|to taste" }
  ],
  "dividers": [
    {
      "title": "string (e.g. For the sauce)",
      "ingredients": [
        { "name": "string", "value": 1, "measurement": "bottle|can|item|g|kg|mL|L|tbsp|tsp|cup|to taste" }
      ]
    }
  ],
  "methods": [
    { "value": "string (single instruction step without leading step number)" }
  ],
  "equipments": [
    { "name": "string" }
  ]
}"""

fun buildRecipeInstructions(config: RecipePromptConfig): String {
    val lines = mutableListOf<String>()
    lines.add("- Source style (${config.preset.label}): ${config.preset.guidance}")
    lines.add("- Units (${config.unitPreference.label}): ${config.unitPreference.guidance}")
    lines.add("- Allowed ingredient measurements ONLY: bottle, can, item, g, kg, mL, L, tbsp, tsp, cup, to taste.")
    lines.add("- Extract the recipe title into \"title\" and numeric serving count into \"portion.value\" (use a single number, e.g. 4 for '4-6 servings').")

    if (config.extractDividers) {
        lines.add("- If ingredients are split into named sub-sections (e.g. 'For the sauce', 'Filling', 'Topping', 'Dressing'), put those groups in \"dividers\" and keep ungrouped ingredients in \"ingredients\".")
    } else {
        lines.add("- Do NOT split ingredients into dividers; put all ingredients in the flat \"ingredients\" array and set \"dividers\" to [].")
    }

    if (config.detectEquipment) {
        lines.add("- List notable cookware or tools explicitly mentioned in the recipe (e.g. baking tray, blender, saucepan) in \"equipments\".")
    } else {
        lines.add("- Set \"equipments\" to [].")
    }

    if (config.ignoreNonRecipeText) {
        lines.add("- Ignore non-recipe text such as ads, stories, ratings, comments, nutritional info, cook's notes unrelated to steps, and navigation labels.")
    }

    val custom = config.customInstructions.trim()
    if (custom.isNotEmpty()) {
        lines.add("- Additional user instructions: $custom")
    }

    return lines.joinToString("\n")
}

fun buildRecipePrompt(plainTextRecipe: String, config: RecipePromptConfig): String {
    val instructions = buildRecipeInstructions(config)
    val template = config.customPromptTemplate.takeIf { it.isNotBlank() } ?: DEFAULT_PROMPT_TEMPLATE

    val hasInstructions = template.contains("{{INSTRUCTIONS}}")
    val hasSchema = template.contains("{{SCHEMA}}")
    val hasRecipeText = template.contains("{{RECIPE_TEXT}}")

    var result = template
        .replace("{{INSTRUCTIONS}}", instructions)
        .replace("{{SCHEMA}}", COMPACT_RECIPE_SCHEMA)
        .replace("{{RECIPE_TEXT}}", plainTextRecipe)

    val extras = mutableListOf<String>()
    if (!hasInstructions) {
        extras.add("Instructions:\n$instructions")
    }
    if (!hasSchema) {
        extras.add("JSON format:\n$COMPACT_RECIPE_SCHEMA")
    }
    if (!hasRecipeText) {
        extras.add("Recipe text:\n\"\"\"\n$plainTextRecipe\n\"\"\"")
    }

    if (extras.isNotEmpty()) {
        result = result.trimEnd() + "\n\n" + extras.joinToString("\n\n") + "\n\nJSON output:"
    }

    return result.trimIndent()
}

object PromptPreferences {
    private const val PREFS_NAME = "recipe_prompt_prefs"
    private const val KEY_PRESET = "preset"
    private const val KEY_UNIT_PREF = "unit_preference"
    private const val KEY_EXTRACT_DIVIDERS = "extract_dividers"
    private const val KEY_DETECT_EQUIPMENT = "detect_equipment"
    private const val KEY_IGNORE_NOISE = "ignore_non_recipe_text"
    private const val KEY_CUSTOM_INSTRUCTIONS = "custom_instructions"
    private const val KEY_CUSTOM_TEMPLATE = "custom_prompt_template"

    fun load(context: Context): RecipePromptConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val presetName = prefs.getString(KEY_PRESET, RecipeSourcePreset.AUTO.name)
        val unitPrefName = prefs.getString(KEY_UNIT_PREF, UnitPreference.KEEP_ORIGINAL.name)

        val preset = RecipeSourcePreset.entries.firstOrNull { it.name == presetName }
            ?: RecipeSourcePreset.AUTO
        val unitPref = UnitPreference.entries.firstOrNull { it.name == unitPrefName }
            ?: UnitPreference.KEEP_ORIGINAL

        return RecipePromptConfig(
            preset = preset,
            unitPreference = unitPref,
            extractDividers = prefs.getBoolean(KEY_EXTRACT_DIVIDERS, true),
            detectEquipment = prefs.getBoolean(KEY_DETECT_EQUIPMENT, true),
            ignoreNonRecipeText = prefs.getBoolean(KEY_IGNORE_NOISE, true),
            customInstructions = prefs.getString(KEY_CUSTOM_INSTRUCTIONS, "") ?: "",
            customPromptTemplate = prefs.getString(KEY_CUSTOM_TEMPLATE, "") ?: ""
        )
    }

    fun save(context: Context, config: RecipePromptConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_PRESET, config.preset.name)
            .putString(KEY_UNIT_PREF, config.unitPreference.name)
            .putBoolean(KEY_EXTRACT_DIVIDERS, config.extractDividers)
            .putBoolean(KEY_DETECT_EQUIPMENT, config.detectEquipment)
            .putBoolean(KEY_IGNORE_NOISE, config.ignoreNonRecipeText)
            .putString(KEY_CUSTOM_INSTRUCTIONS, config.customInstructions)
            .putString(KEY_CUSTOM_TEMPLATE, config.customPromptTemplate)
            .apply()
    }
}

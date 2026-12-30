package com.example.recipe.helpers

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

data class RecipeParseOutcome(
    val json: String,
    val usedOnDeviceAi: Boolean,
    val extractedText: String? = null,
    val aiFallbackReason: String? = null,
    val appliedRotationDegrees: Int = 0
)

data class OcrResult(
    val text: String,
    val uprightBitmap: Bitmap,
    val appliedRotationDegrees: Int = 0
)

internal data class TextBlockBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

class RecipeParser {

    companion object {
        private const val TAG = "RecipeParser"

        private val prettyJson = Json {
            prettyPrint = true
            isLenient = true
            ignoreUnknownKeys = true
        }

        private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

        private val BULLET_PREFIX_REGEX = Regex("""^[\s•▢□▪▫◦‣⁃\-*–—·✓✔☐☑]+""")

        private val PORTION_EXTRACT_REGEX = Regex(
            """\b(?:serves|servings?|portions?|yields?|makes)\s*[:\-]?\s*(\d+(?:[.,]\d+)?(?:\s*[-–]\s*\d+(?:[.,]\d+)?)?)""",
            RegexOption.IGNORE_CASE
        )

        private val BYLINE_REGEX = Regex(
            """^(?:by|recipe\s+by|words\s+by|photography\s+by|styled\s+by)\s+[A-Z]""",
            RegexOption.IGNORE_CASE
        )

        private val MAGAZINE_FOOTER_REGEX = Regex("""^\d{1,3}\s+[A-Z][A-Z\s]{1,20}\|.*$""")

        private val COOKS_NOTE_REGEX = Regex(
            """^(?:cook'?s?|chef'?s?|recipe)\s+notes?\s*:""",
            RegexOption.IGNORE_CASE
        )

        private val ALL_CAPS_DIVIDER_REGEX = Regex("""^[A-Z][A-Z\s&'\-]{2,28}$""")

        private val TRAILING_SERVES_REGEX = Regex(
            """\s*\b(?:serves|servings?|yields?|makes)\s*[:\-]?\s*\d+(?:[.,]\d+)?(?:\s*[-–]\s*\d+(?:[.,]\d+)?)?\.?\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val NOISE_LINE_REGEXES = listOf(
            Regex("""^(jump to recipe|print recipe|pin recipe|save recipe|share|rate this recipe|leave a comment|advertisement|sponsored)\b""", RegexOption.IGNORE_CASE),
            Regex("""^(?:prep|cook|total|active|rest|chill|bake|standing|marinate|additional|ready\s+in|hands[- ]on)(?:\s+time\b|\s*[:\-]?\s*\d)""", RegexOption.IGNORE_CASE),
            Regex("""^(calories|nutrition|nutritional info|course|cuisine|keyword|author|rating|votes)\s*:""", RegexOption.IGNORE_CASE),
            Regex("""^\d+(\.\d+)?\s*(from\s+\d+\s+votes?|stars?)\b""", RegexOption.IGNORE_CASE),
            Regex("""^page\s+\d+$""", RegexOption.IGNORE_CASE),
            Regex("""^\d{1,3}$"""),
            BYLINE_REGEX,
            MAGAZINE_FOOTER_REGEX
        )

        private val STANDALONE_SEASONING_REGEX = Regex(
            """^(?:(?:sea|kosher|flaky|fine|coarse|cracked|freshly\s+ground|ground|black|white|whole)\s+){0,3}(?:salt|pepper)(?:\s+and\s+(?:(?:sea|kosher|flaky|fine|coarse|cracked|freshly\s+ground|ground|black|white|whole)\s+){0,3}(?:salt|pepper))?$""",
            RegexOption.IGNORE_CASE
        )

        private val PREP_CONTINUATION_WORDS = listOf(
            "cut ", "chopped", "diced", "sliced", "peeled", "grated", "crushed", "minced",
            "separated", "roughly", "finely", "thinly", "horizontally", "lengthways", "lengthwise",
            "halved", "quartered", "pitted", "drained", "rinsed", "blanched", "melted", "softened",
            "plus ", "at room temperature", "optional", "to serve", "trimmed", "deseeded", "zested",
            "juiced", "beaten", "whisked", "sifted", "crumbled", "shredded", "torn", "packed"
        )

        private val EXPLICIT_STEP_REGEX = Regex("""^\d+[\.\)]\s+""")
        private val STEP_WORD_REGEX = Regex("""^step\s+\d+[:.\-\s]+""", RegexOption.IGNORE_CASE)
        private val SPACE_NUMBERED_STEP_REGEX = Regex("""^(\d{1,2})\s+([A-Z][a-zA-Z]+)(.*)$""")

        private val DIVIDER_HEADER_REGEX = Regex(
            """^(for\s+(the\s+)?[a-z0-9\s&'\-]+|[a-z0-9\s&'\-]{2,30}):$""",
            RegexOption.IGNORE_CASE
        )

        private val IGNORED_DIVIDER_TITLES = setOf(
            "ingredients", "ingredient", "method", "methods", "instructions",
            "instruction", "directions", "direction", "steps", "step",
            "preparation", "prep", "how to make", "equipment", "tools",
            "serves", "servings", "portion", "portions", "yield", "notes", "note",
            "tips", "tip", "nutrition", "calories"
        )

        private val UNICODE_FRACTIONS = mapOf(
            '½' to " 1/2",
            '¼' to " 1/4",
            '¾' to " 3/4",
            '⅓' to " 1/3",
            '⅔' to " 2/3",
            '⅛' to " 1/8",
            '⅜' to " 3/8",
            '⅝' to " 5/8",
            '⅞' to " 7/8"
        )

        // Tokens that cleanly map to dedicated app measurements and should be stripped from ingredient names
        private val STRIPPABLE_UNIT_TOKENS_LOWER = setOf(
            "g", "gram", "grams", "gr", "gm", "gms",
            "kg", "kilogram", "kilograms", "kilo", "kilos",
            "ml", "milliliter", "milliliters", "millilitre", "millilitres",
            "l", "liter", "liters", "litre", "litres",
            "tbsp", "tbs", "tb", "tablespoon", "tablespoons",
            "tsp", "teaspoon", "teaspoons",
            "cup", "cups", "c",
            "can", "cans", "tin", "tins",
            "bottle", "bottles",
            "item", "items", "piece", "pieces", "pc", "pcs"
        )

        // Broad unit recognition (includes descriptive container/count nouns kept in ingredient names)
        private val RECOGNIZED_UNIT_TOKENS_LOWER = STRIPPABLE_UNIT_TOKENS_LOWER + setOf(
            "pinch", "pinches", "dash", "dashes", "whole",
            "clove", "cloves", "slice", "slices", "bunch", "bunches",
            "bulb", "bulbs", "sprig", "sprigs", "stalk", "stalks",
            "leaf", "leaves", "head", "heads",
            "pkg", "package", "packages", "packet", "packets", "pkt", "pkts",
            "bag", "bags", "box", "boxes",
            "oz", "ounce", "ounces", "lb", "lbs", "pound", "pounds"
        )

        private val INSTRUCTION_VERBS = listOf(
            "preheat", "mix", "bake", "stir", "whisk", "heat", "place", "add", "combine",
            "cook", "pour", "serve", "chop", "slice", "dice", "boil", "simmer", "cover",
            "remove", "transfer", "set aside", "top with", "garnish", "blend", "grease",
            "line", "season", "drain", "melt", "fold", "knead", "roast", "fry", "saute", "sauté",
            "bring", "reduce", "brush", "spread", "sprinkle", "arrange", "let", "allow",
            "cool", "chill", "refrigerate", "freeze", "toast", "grill", "broil", "steam",
            "beat", "cream", "toss", "divide", "scoop", "drizzle", "peel", "grate", "mash",
            "rinse", "pat", "rub", "marinate", "strain", "warm", "brown", "sear", "turn",
            "flip", "wrap", "cut", "roll", "press", "shape", "spoon", "layer"
        )

        private val EQUIPMENT_KEYWORDS = mapOf(
            "baking paper" to "Baking paper",
            "parchment paper" to "Baking paper",
            "baking tray" to "Baking tray",
            "baking sheet" to "Baking tray",
            "sheet pan" to "Baking tray",
            "baking dish" to "Baking dish",
            "oven dish" to "Baking dish",
            "casserole dish" to "Baking dish",
            "roasting tin" to "Roasting pan",
            "roasting pan" to "Roasting pan",
            "cake tin" to "Cake tin",
            "loaf tin" to "Loaf tin",
            "springform" to "Springform pan",
            "blender" to "Blender",
            "food processor" to "Food processor",
            "stand mixer" to "Stand mixer",
            "hand mixer" to "Hand mixer",
            "whisk" to "Whisk",
            "mixing bowl" to "Mixing bowl",
            "frying pan" to "Frying pan",
            "skillet" to "Frying pan",
            "wok" to "Wok",
            "rolling pin" to "Rolling pin",
            "saucepan" to "Saucepan",
            "dutch oven" to "Dutch oven",
            "muffin tin" to "Muffin tin",
            "spatula" to "Spatula",
            "grater" to "Grater",
            "colander" to "Colander",
            "sieve" to "Sieve",
            "strainer" to "Strainer",
            "slow cooker" to "Slow cooker",
            "air fryer" to "Air fryer",
            "thermometer" to "Thermometer"
        )

        private fun safeLogWarn(message: String, throwable: Throwable? = null) {
            runCatching {
                if (throwable != null) {
                    Log.w(TAG, message, throwable)
                } else {
                    Log.w(TAG, message)
                }
            }
        }
    }

    private suspend fun recognizeVisionText(bitmap: Bitmap): Text = suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        continuation.invokeOnCancellation {
            runCatching { recognizer.close() }
        }
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    runCatching { recognizer.close() }
                    continuation.resume(visionText)
                }
                .addOnFailureListener { e ->
                    runCatching { recognizer.close() }
                    continuation.resumeWithException(e)
                }
        } catch (e: Exception) {
            runCatching { recognizer.close() }
            continuation.resumeWithException(e)
        }
    }

    /**
     * Given recognized line angles (clockwise degrees in [-180, 180]) paired with text length weights,
     * returns the clockwise rotation degrees (0, 90, 180, or 270) needed to make the image upright.
     */
    internal fun determineCorrectiveRotationDegrees(lineAnglesWithWeights: List<Pair<Float, Int>>): Int {
        if (lineAnglesWithWeights.isEmpty()) return 0

        val buckets = mutableMapOf(0 to 0, 90 to 0, 180 to 0, 270 to 0)
        for ((rawAngle, weight) in lineAnglesWithWeights) {
            if (weight <= 0 || rawAngle.isNaN()) continue
            var angle = rawAngle % 360f
            if (angle > 180f) angle -= 360f
            if (angle <= -180f) angle += 360f

            val bucket = when {
                angle in -45f..45f -> 0
                angle in 45f..135f -> 90
                angle in -135f..-45f -> 270
                else -> 180
            }
            buckets[bucket] = (buckets[bucket] ?: 0) + weight
        }

        val dominant = buckets.maxByOrNull { it.value }?.key ?: 0
        // If text itself is rotated clockwise by `dominant` degrees, rotate the bitmap counter-clockwise by that amount.
        return when (dominant) {
            90 -> 270
            180 -> 180
            270 -> 90
            else -> 0
        }
    }

    /**
     * Runs OCR on the bitmap, detects sideways/upside-down text via ML Kit line angles, rotates the bitmap
     * upright if needed, re-runs OCR on the upright image, and returns column-ordered text + upright bitmap.
     */
    suspend fun extractTextWithAutoOrientation(bitmap: Bitmap): OcrResult {
        val initialText = recognizeVisionText(bitmap)
        val initialAngleWeights = initialText.textBlocks.flatMap { block ->
            block.lines.map { line -> line.angle to line.text.trim().length }
        }
        val firstRotation = determineCorrectiveRotationDegrees(initialAngleWeights)

        var totalRotation = firstRotation
        var finalBitmap: Bitmap
        var finalVisionText: Text
        if (firstRotation != 0) {
            finalBitmap = rotateBitmap(bitmap, firstRotation.toFloat())
            finalVisionText = recognizeVisionText(finalBitmap)

            // Self-check post-rotation angles in case a second correction (e.g. 180°) is still needed
            val secondAngleWeights = finalVisionText.textBlocks.flatMap { block ->
                block.lines.map { line -> line.angle to line.text.trim().length }
            }
            val secondRotation = determineCorrectiveRotationDegrees(secondAngleWeights)
            if (secondRotation != 0) {
                finalBitmap = rotateBitmap(finalBitmap, secondRotation.toFloat())
                finalVisionText = recognizeVisionText(finalBitmap)
                totalRotation = (totalRotation + secondRotation) % 360
            }
        } else {
            finalBitmap = bitmap
            finalVisionText = initialText
        }

        val orderedText = orderVisionTextBlocks(finalVisionText, finalBitmap.width)
        return OcrResult(
            text = orderedText,
            uprightBitmap = finalBitmap,
            appliedRotationDegrees = totalRotation
        )
    }

    /**
     * Extracts plain text from an image/photo of a recipe using on-device ML Kit Text Recognition,
     * with auto-orientation correction and column-aware block ordering.
     */
    suspend fun extractTextFromImage(bitmap: Bitmap): String {
        return extractTextWithAutoOrientation(bitmap).text
    }

    private fun orderVisionTextBlocks(visionText: Text, imageWidth: Int): String {
        val boxes = visionText.textBlocks.mapNotNull { block ->
            val bounds = block.boundingBox ?: return@mapNotNull null
            val sortedLines = if (block.lines.isNotEmpty() && block.lines.all { it.boundingBox != null }) {
                block.lines.sortedBy { it.boundingBox!!.top }.joinToString("\n") { it.text.trim() }
            } else {
                block.text.trim()
            }
            if (sortedLines.isBlank()) return@mapNotNull null
            TextBlockBox(
                text = sortedLines,
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom
            )
        }
        if (boxes.size < 2 || imageWidth <= 0) {
            return visionText.text
        }
        return orderTextBlockBoxes(boxes, imageWidth).joinToString("\n\n").ifBlank { visionText.text }
    }

    /**
     * Orders text block boxes disjointly (each block emitted at most once) using dynamic gutter detection
     * based on the actual horizontal text span rather than assuming the gutter sits at imageWidth / 2.
     */
    internal fun orderTextBlockBoxes(blocks: List<TextBlockBox>, imageWidth: Int): List<String> {
        if (blocks.size < 2 || imageWidth <= 0) {
            return blocks.map { it.text }
        }

        val minLeft = blocks.minOf { it.left }
        val maxRight = blocks.maxOf { it.right }
        val textSpan = (maxRight - minLeft).coerceAtLeast(1)
        val narrowThreshold = textSpan * 0.62f
        val tol = textSpan * 0.05f
        val minGutterX = minLeft + textSpan * 0.22f
        val maxGutterX = maxRight - textSpan * 0.22f

        val narrowIndices = blocks.indices.filter { idx ->
            (blocks[idx].right - blocks[idx].left) < narrowThreshold
        }

        val candidateGutters = mutableListOf<Float>()
        val spanMid = (minLeft + maxRight) / 2f
        if (spanMid in minGutterX..maxGutterX) {
            candidateGutters.add(spanMid)
        }
        for (i in narrowIndices.indices) {
            val a = blocks[narrowIndices[i]]
            for (j in i + 1 until narrowIndices.size) {
                val b = blocks[narrowIndices[j]]
                val verticalOverlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                if (verticalOverlap <= 0) continue

                val leftBox = if (a.left <= b.left) a else b
                val rightBox = if (a.left <= b.left) b else a
                if (rightBox.left >= leftBox.right - textSpan * 0.04f) {
                    val gutter = (leftBox.right + rightBox.left) / 2f
                    if (gutter in minGutterX..maxGutterX) {
                        candidateGutters.add(gutter)
                    }
                }
            }
        }

        data class SplitCandidate(
            val left: List<TextBlockBox>,
            val right: List<TextBlockBox>,
            val spanning: List<TextBlockBox>,
            val score: Int
        )

        var bestSplit: SplitCandidate? = null
        for (gutterX in candidateGutters.distinctBy { (it / 5f).toInt() }) {
            val leftIndices = mutableSetOf<Int>()
            val rightIndices = mutableSetOf<Int>()
            val spanningIndices = mutableSetOf<Int>()

            for ((index, block) in blocks.withIndex()) {
                val width = block.right - block.left
                val blockCenterX = (block.left + block.right) / 2f
                val isNarrow = width < narrowThreshold

                when {
                    isNarrow && blockCenterX < gutterX && block.right <= gutterX + tol -> {
                        leftIndices.add(index)
                    }
                    isNarrow && blockCenterX >= gutterX && block.left >= gutterX - tol -> {
                        rightIndices.add(index)
                    }
                    else -> {
                        spanningIndices.add(index)
                    }
                }
            }

            if (leftIndices.isEmpty() || rightIndices.isEmpty()) continue

            val leftBlocks = leftIndices.map { blocks[it] }
            val rightBlocks = rightIndices.map { blocks[it] }
            val spanningBlocks = spanningIndices.map { blocks[it] }

            val hasVerticalPair = leftBlocks.any { l ->
                rightBlocks.any { r ->
                    val overlap = minOf(l.bottom, r.bottom) - maxOf(l.top, r.top)
                    overlap > 0 && r.left >= l.right - textSpan * 0.04f
                }
            }
            if (!hasVerticalPair) continue

            val crossingSpanning = spanningBlocks.count { it.left < gutterX && it.right > gutterX }
            val gapWidth = (rightBlocks.minOf { it.left } - leftBlocks.maxOf { it.right }).coerceIn(-100, 100)
            val score = (leftBlocks.size + rightBlocks.size) * 100 - crossingSpanning * 150 + gapWidth

            if (bestSplit == null || score > bestSplit.score) {
                bestSplit = SplitCandidate(leftBlocks, rightBlocks, spanningBlocks, score)
            }
        }

        val ordered = if (bestSplit != null) {
            val columnStartTop = minOf(
                bestSplit.left.minOf { it.top },
                bestSplit.right.minOf { it.top }
            )
            val topSpanning = bestSplit.spanning.filter { it.bottom <= columnStartTop + 40 }.sortedBy { it.top }
            val bottomSpanning = bestSplit.spanning.filter { it.bottom > columnStartTop + 40 }.sortedBy { it.top }

            topSpanning +
                bestSplit.left.sortedBy { it.top } +
                bestSplit.right.sortedBy { it.top } +
                bottomSpanning
        } else {
            blocks.sortedWith { a, b ->
                val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                val minHeight = minOf(a.bottom - a.top, b.bottom - b.top).coerceAtLeast(1)
                if (overlap > minHeight * 0.5f) {
                    a.left.compareTo(b.left)
                } else {
                    a.top.compareTo(b.top)
                }
            }
        }

        return ordered.map { it.text }
    }

    /**
     * Converts a photo/image of a recipe into structured JSON using auto-oriented OCR + on-device AI (with local fallback).
     */
    suspend fun convertImageToRecipeJson(
        bitmap: Bitmap,
        context: Context,
        config: RecipePromptConfig = RecipePromptConfig()
    ): Result<RecipeParseOutcome> {
        return try {
            val ocr = extractTextWithAutoOrientation(bitmap)
            if (ocr.text.isBlank()) {
                Result.failure(Exception("No text could be recognized in the image. Please try a clearer photo."))
            } else {
                convertTextToRecipeJson(ocr.text, context, config).map { outcome ->
                    outcome.copy(appliedRotationDegrees = ocr.appliedRotationDegrees)
                }
            }
        } catch (e: Exception) {
            Result.failure(Exception("Failed to read recipe from image: ${e.message}"))
        }
    }

    /**
     * Converts plain text recipe into structured JSON using On-Device Gemini Nano (ML Kit Prompt API),
     * with an intelligent local parser fallback when the on-device model is unavailable or fails.
     */
    suspend fun convertTextToRecipeJson(
        plainTextRecipe: String,
        context: Context,
        config: RecipePromptConfig = RecipePromptConfig()
    ): Result<RecipeParseOutcome> {
        var fallbackReason: String? = null

        // 1. Try On-Device Gemini Nano via ML Kit GenAI Prompt API
        val generativeModel = try {
            Generation.getClient()
        } catch (e: Exception) {
            safeLogWarn("Failed to create ML Kit GenAI client", e)
            fallbackReason = "On-device AI unavailable"
            null
        }

        if (generativeModel != null) {
            try {
                val status = generativeModel.checkStatus()
                if (status == FeatureStatus.AVAILABLE) {
                    val prompt = buildRecipePrompt(plainTextRecipe, config)
                    val response = generativeModel.generateContent(prompt)
                    val text = response.candidates.firstOrNull()?.text.orEmpty()
                    val extractedJson = extractJsonObject(text)
                    if (extractedJson != null) {
                        val sanitized = sanitizeRecipeJson(extractedJson, plainTextRecipe, config)
                        if (sanitized != null) {
                            return Result.success(
                                RecipeParseOutcome(
                                    json = sanitized,
                                    usedOnDeviceAi = true,
                                    extractedText = plainTextRecipe
                                )
                            )
                        } else {
                            safeLogWarn("On-device AI JSON failed sanitization: ${extractedJson.take(200)}")
                            fallbackReason = "AI returned malformed JSON"
                        }
                    } else {
                        safeLogWarn("On-device AI returned no valid JSON object: ${text.take(200)}")
                        fallbackReason = "AI returned unexpected format"
                    }
                } else {
                    safeLogWarn("On-device AI status is not AVAILABLE: $status")
                    fallbackReason = when (status) {
                        FeatureStatus.DOWNLOADABLE -> "On-device AI model not downloaded yet"
                        FeatureStatus.DOWNLOADING -> "On-device AI model downloading"
                        else -> "On-device AI unavailable on this device"
                    }
                }
            } catch (e: Exception) {
                safeLogWarn("On-device AI generation failed, falling back to local parser", e)
                fallbackReason = "AI error: ${e.message ?: "unknown"}"
            } finally {
                runCatching { generativeModel.close() }
            }
        }

        // 2. Intelligent local fallback parser (100% offline, guaranteed)
        return try {
            val jsonResult = parseRecipeTextLocally(plainTextRecipe, config)
            Result.success(
                RecipeParseOutcome(
                    json = jsonResult,
                    usedOnDeviceAi = false,
                    extractedText = plainTextRecipe,
                    aiFallbackReason = fallbackReason
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception("Could not parse recipe format: ${e.message}"))
        }
    }

    /**
     * Extracts the first balanced JSON object `{ ... }` from raw LLM output, handling markdown fences and preamble text.
     */
    internal fun extractJsonObject(rawText: String): String? {
        var cleaned = rawText.trim()
        if (cleaned.isEmpty()) return null

        cleaned = cleaned
            .replace(Regex("""```(?:json)?\s*""", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()

        val startIndex = cleaned.indexOf('{')
        if (startIndex == -1) return null

        var depth = 0
        var inString = false
        var escapeNext = false
        for (i in startIndex until cleaned.length) {
            val c = cleaned[i]
            if (escapeNext) {
                escapeNext = false
                continue
            }
            if (c == '\\' && inString) {
                escapeNext = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                when (c) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return cleaned.substring(startIndex, i + 1)
                        }
                    }
                }
            }
        }

        // Never return a truncated/unbalanced JSON object
        return null
    }

    /**
     * Sanitizes raw JSON string to ensure all types match Kotlin serialization data classes.
     * Returns null if the raw string is not a valid JSON object so callers can fall back safely.
     */
    internal fun sanitizeRecipeJson(
        rawJson: String,
        originalText: String,
        config: RecipePromptConfig = RecipePromptConfig()
    ): String? {
        val parsedElement = try {
            prettyJson.parseToJsonElement(rawJson)
        } catch (e: Exception) {
            safeLogWarn("Failed to parse JSON in sanitizeRecipeJson", e)
            return null
        }

        val root = parsedElement as? JsonObject ?: return null

        val rawTitle = root["title"]?.asStringOrNull()?.trim().orEmpty()
        val title = rawTitle.ifBlank { extractTitleFromText(originalText) }

        val rawUrl = root["url"]?.asStringOrNull()?.trim().orEmpty()
        val url = rawUrl.ifBlank { extractFirstUrl(originalText) }

        val sanitizedPortion = sanitizePortion(root["portion"], originalText)
        val sanitizedIngredients = sanitizeIngredientsArray(root["ingredients"])

        val sanitizedDividers = if (config.extractDividers) {
            sanitizeDividersArray(root["dividers"])
        } else {
            buildJsonArray {}
        }

        val sanitizedMethods = sanitizeMethodsArray(root["methods"])

        val sanitizedEquipments = if (config.detectEquipment) {
            sanitizeEquipmentsArray(root["equipments"])
        } else {
            buildJsonArray {}
        }

        val sanitizedRoot = buildJsonObject {
            put("title", title)
            put("url", url)
            put("portion", sanitizedPortion)
            put("ingredients", sanitizedIngredients)
            put("dividers", sanitizedDividers)
            put("methods", sanitizedMethods)
            put("equipments", sanitizedEquipments)
        }

        return prettyJson.encodeToString(JsonObject.serializer(), sanitizedRoot)
    }

    private fun sanitizePortion(element: JsonElement?, originalText: String): JsonObject {
        val obj = element as? JsonObject
        val rawValue = obj?.get("value")
        val value = when {
            rawValue == null -> extractPortionValueFromText(originalText)
            rawValue is JsonPrimitive && rawValue.floatOrNull != null -> rawValue.floatOrNull!!
            rawValue is JsonPrimitive -> parseQuantity(rawValue.contentOrNull.orEmpty())
            else -> 1f
        }.let { if (it <= 0f) 1f else roundToTwoDecimals(it) }

        val rawMeasurement = obj?.get("measurement")?.asStringOrNull()?.trim().orEmpty()
        val measurement = normalizePortionMeasurement(rawMeasurement)

        return buildJsonObject {
            put("value", value)
            put("measurement", measurement)
        }
    }

    private fun sanitizeIngredientsArray(element: JsonElement?): JsonArray {
        val arr = element as? JsonArray ?: return buildJsonArray {}
        return buildJsonArray {
            for (item in arr) {
                val obj = item as? JsonObject ?: continue
                val name = obj["name"]?.asStringOrNull()?.trim().orEmpty()
                if (name.isBlank()) continue

                val rawVal = obj["value"]
                val numericVal = when {
                    rawVal is JsonPrimitive && rawVal.floatOrNull != null -> rawVal.floatOrNull!!
                    rawVal is JsonPrimitive -> parseQuantity(rawVal.contentOrNull.orEmpty())
                    else -> 1f
                }

                val rawMeasurement = obj["measurement"]?.asStringOrNull()?.trim().orEmpty()
                val measurement = if (rawMeasurement.isBlank()) "item" else matchMeasurement(rawMeasurement)

                add(buildJsonObject {
                    put("name", name)
                    put("value", roundToTwoDecimals(numericVal))
                    put("measurement", measurement)
                })
            }
        }
    }

    private fun sanitizeDividersArray(element: JsonElement?): JsonArray {
        val arr = element as? JsonArray ?: return buildJsonArray {}
        return buildJsonArray {
            for (item in arr) {
                val obj = item as? JsonObject ?: continue
                val title = obj["title"]?.asStringOrNull()?.trim().orEmpty()
                if (title.isBlank()) continue
                val dividerIngredients = sanitizeIngredientsArray(obj["ingredients"])
                val dividerMethods = sanitizeMethodsArray(obj["methods"])

                add(buildJsonObject {
                    put("title", title)
                    put("ingredients", dividerIngredients)
                    if (dividerMethods.isNotEmpty()) {
                        put("methods", dividerMethods)
                    }
                })
            }
        }
    }

    private fun sanitizeMethodsArray(element: JsonElement?): JsonArray {
        val arr = element as? JsonArray ?: return buildJsonArray {}
        return buildJsonArray {
            for (item in arr) {
                val rawValue = when (item) {
                    is JsonObject -> item["value"]?.asStringOrNull().orEmpty()
                    is JsonPrimitive -> item.contentOrNull.orEmpty()
                    else -> ""
                }
                val cleaned = cleanStepPrefix(rawValue, stripSpaceNumbered = false).trim()
                if (cleaned.isNotBlank()) {
                    add(buildJsonObject {
                        put("value", cleaned)
                    })
                }
            }
        }
    }

    private fun sanitizeEquipmentsArray(element: JsonElement?): JsonArray {
        val arr = element as? JsonArray ?: return buildJsonArray {}
        val seen = mutableSetOf<String>()
        return buildJsonArray {
            for (item in arr) {
                val name = when (item) {
                    is JsonObject -> item["name"]?.asStringOrNull().orEmpty()
                    is JsonPrimitive -> item.contentOrNull.orEmpty()
                    else -> ""
                }.trim()
                if (name.isNotBlank() && seen.add(name.lowercase())) {
                    add(buildJsonObject {
                        put("name", name)
                    })
                }
            }
        }
    }

    private fun JsonElement.asStringOrNull(): String? {
        return (this as? JsonPrimitive)?.contentOrNull
    }

    private fun extractFirstUrl(plainText: String): String {
        return URL_REGEX.find(plainText)?.value?.trimEnd('.', ',', ')', ']') ?: ""
    }

    private fun extractPortionValueFromText(plainText: String): Float {
        val match = PORTION_EXTRACT_REGEX.find(plainText)
        if (match != null) {
            return parseQuantity(match.groupValues[1])
        }
        return 4f
    }

    private fun isMetadataOrHeaderLine(line: String): Boolean {
        val lower = line.lowercase().trim()
        return isNoiseLine(line) ||
            URL_REGEX.matches(line) ||
            COOKS_NOTE_REGEX.containsMatchIn(line) ||
            PORTION_EXTRACT_REGEX.containsMatchIn(line) ||
            lower.startsWith("serves") ||
            lower.startsWith("serving") ||
            lower.startsWith("portion") ||
            lower.startsWith("yield") ||
            lower.startsWith("makes ") ||
            lower.startsWith("ingredient") ||
            lower.startsWith("method") ||
            lower.startsWith("instruction") ||
            lower.startsWith("direction") ||
            lower.startsWith("step") ||
            lower.startsWith("equipment")
    }

    private fun startsWithQuantityOrBullet(line: String): Boolean {
        val trimmed = line.trim()
        if (BULLET_PREFIX_REGEX.containsMatchIn(trimmed) && trimmed.replace(BULLET_PREFIX_REGEX, "").trim() != trimmed) {
            return true
        }
        val firstChar = trimmed.firstOrNull() ?: return false
        return firstChar.isDigit() || UNICODE_FRACTIONS.containsKey(firstChar)
    }

    private fun parseDividerHeaderTitle(line: String): String? {
        val stripped = line.replace(BULLET_PREFIX_REGEX, "").trim()
        if (stripped.isBlank()) return null

        val colonMatch = DIVIDER_HEADER_REGEX.matchEntire(stripped)
        if (colonMatch != null) {
            val headerName = colonMatch.groupValues[1].trim()
            if (headerName.lowercase() !in IGNORED_DIVIDER_TITLES && !headerName.any { it.isDigit() }) {
                return headerName
            }
        }

        if (ALL_CAPS_DIVIDER_REGEX.matches(stripped) &&
            stripped.lowercase() !in IGNORED_DIVIDER_TITLES &&
            !stripped.any { it.isDigit() }
        ) {
            return stripped.lowercase().split(Regex("""\s+""")).joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }

        return null
    }

    private fun isStandaloneSeasoning(line: String): Boolean {
        return STANDALONE_SEASONING_REGEX.matches(line.trim().trimEnd(',', ';'))
    }

    private fun looksLikeWrappedContinuation(prevName: String, strippedLine: String): Boolean {
        val trimmedLine = strippedLine.trim()
        if (trimmedLine.isEmpty() || !trimmedLine.first().isLowerCase()) return false
        if (trimmedLine.lowercase().contains("to taste")) return false

        val prevTrimmed = prevName.trim()
        val prevLower = prevTrimmed.lowercase()

        // Definite syntactic continuation from previous line
        if (prevTrimmed.endsWith(',') || prevTrimmed.endsWith('(') || prevTrimmed.endsWith('/') ||
            Regex("""\b(?:or|and|with|of)$""").containsMatchIn(prevLower)
        ) {
            return true
        }

        // Never swallow standalone seasonings like "sea salt and ground pepper" or "cracked black pepper"
        if (isStandaloneSeasoning(trimmedLine)) return false

        val lower = trimmedLine.lowercase()
        return prevTrimmed.contains(',') || PREP_CONTINUATION_WORDS.any { lower.startsWith(it) }
    }

    private fun findTitleAndIntroCutoff(
        lines: List<String>,
        ignoreNonRecipeText: Boolean
    ): Triple<String, Set<Int>, Int> {
        // Locate the start of the actual recipe body (header, metadata, divider, or run of >=2 ingredients)
        var bodyStartIdx = -1
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.isBlank()) continue
            val lower = trimmed.lowercase()
            val isExplicitHeader = lower.startsWith("ingredient") ||
                (isNoiseLine(trimmed) && Regex("""\b(?:prep|cook|serves|servings?|yield|portion)\b""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) ||
                (parseDividerHeaderTitle(trimmed) != null)
            val isIngredientRun = looksLikeIngredientLine(trimmed) && hasUpcomingIngredientLine(lines, i)

            if (isExplicitHeader || isIngredientRun) {
                bodyStartIdx = i
                break
            }
        }

        if (bodyStartIdx > 0) {
            val titleParts = mutableListOf<String>()
            val titleIndices = mutableSetOf<Int>()
            var idx = bodyStartIdx - 1
            while (idx >= 0 && titleParts.size < 3) {
                val candidate = lines[idx].trim()
                if (candidate.isBlank() ||
                    BYLINE_REGEX.containsMatchIn(candidate) ||
                    URL_REGEX.matches(candidate) ||
                    MAGAZINE_FOOTER_REGEX.matches(candidate)
                ) {
                    if (titleParts.isNotEmpty()) break
                    idx--
                    continue
                }
                if (candidate.length > 55 ||
                    candidate.endsWith('.') ||
                    candidate.endsWith('!') ||
                    candidate.endsWith('?') ||
                    candidate.endsWith(':') ||
                    isMetadataOrHeaderLine(candidate) ||
                    startsWithQuantityOrBullet(candidate) ||
                    parseDividerHeaderTitle(candidate) != null
                ) {
                    break
                }
                titleParts.add(0, candidate.replace(Regex("""^[#*\s]+"""), "").trim())
                titleIndices.add(idx)
                idx--
            }

            if (titleParts.isNotEmpty()) {
                val titleStart = titleIndices.min()
                val hasMethodsBeforeTitle = lines.take(titleStart).any { line ->
                    val stripped = line.trim().replace(BULLET_PREFIX_REGEX, "").trim()
                    EXPLICIT_STEP_REGEX.containsMatchIn(stripped) ||
                        STEP_WORD_REGEX.containsMatchIn(stripped) ||
                        isSpaceNumberedMethodStep(stripped, inMethodsSection = false)
                }
                val skipBefore = if (ignoreNonRecipeText && !hasMethodsBeforeTitle) titleStart else 0
                return Triple(titleParts.joinToString(" "), titleIndices, skipBefore)
            }
        }

        val (fallbackTitle, fallbackIndices) = extractTitleLines(lines)
        return Triple(fallbackTitle, fallbackIndices, 0)
    }

    private fun extractTitleLines(lines: List<String>): Pair<String, Set<Int>> {
        val titleParts = mutableListOf<String>()
        val consumedIndices = mutableSetOf<Int>()

        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            if (isNoiseLine(line) || URL_REGEX.matches(line)) {
                if (titleParts.isNotEmpty()) break
                continue
            }
            if (isMetadataOrHeaderLine(line) || startsWithQuantityOrBullet(line)) {
                break
            }
            if (DIVIDER_HEADER_REGEX.matches(line)) {
                break
            }
            val cleaned = line.replace(Regex("""^[#*\s]+"""), "").trim()
            if (cleaned.isNotBlank()) {
                val shouldContinueTitle = titleParts.isEmpty() || (
                    titleParts.size < 3 &&
                        line.length <= 45 &&
                        !titleParts.last().endsWith('.') &&
                        !line.endsWith(':') &&
                        (cleaned.first().isLowerCase() || cleaned.split(Regex("""\s+""")).size <= 5)
                    )
                if (shouldContinueTitle) {
                    titleParts.add(cleaned)
                    consumedIndices.add(index)
                } else {
                    break
                }
            }
        }

        if (titleParts.isNotEmpty()) {
            return titleParts.joinToString(" ") to consumedIndices
        }

        // Fallback when OCR put the methods column before the title + metadata block:
        // Look up to 3 short non-step lines immediately preceding PREP/COOK/SERVES metadata.
        val metaIndex = lines.indexOfFirst { line ->
            val trimmed = line.trim()
            isNoiseLine(trimmed) &&
                Regex("""\b(?:prep|cook|serves|servings?|yield|portion)\b""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(trimmed)
        }
        if (metaIndex > 0) {
            val recoveredParts = mutableListOf<String>()
            val recoveredIndices = mutableSetOf<Int>()
            var idx = metaIndex - 1
            while (idx >= 0 && recoveredParts.size < 3) {
                val candidate = lines[idx].trim()
                if (candidate.isBlank() ||
                    candidate.length > 45 ||
                    candidate.endsWith('.') ||
                    candidate.endsWith(':') ||
                    isMetadataOrHeaderLine(candidate) ||
                    startsWithQuantityOrBullet(candidate) ||
                    DIVIDER_HEADER_REGEX.matches(candidate)
                ) {
                    break
                }
                recoveredParts.add(0, candidate.replace(Regex("""^[#*\s]+"""), "").trim())
                recoveredIndices.add(idx)
                idx--
            }
            if (recoveredParts.isNotEmpty()) {
                return recoveredParts.joinToString(" ") to recoveredIndices
            }
        }

        return "" to emptySet()
    }

    private fun looksLikeIngredientLine(rawLine: String): Boolean {
        val trimmed = rawLine.trim()
        if (trimmed.isBlank() || trimmed.length > 80 || trimmed.endsWith('.')) return false
        if (isMetadataOrHeaderLine(trimmed)) return false

        val stripped = trimmed.replace(BULLET_PREFIX_REGEX, "").trim()
        if (stripped.isBlank()) return false
        if (EXPLICIT_STEP_REGEX.containsMatchIn(stripped) || STEP_WORD_REGEX.containsMatchIn(stripped)) return false
        if (isSpaceNumberedMethodStep(stripped, inMethodsSection = false)) return false

        val lower = stripped.lowercase()
        if (INSTRUCTION_VERBS.any { verb -> lower == verb || lower.startsWith("$verb ") || lower.startsWith("$verb,") }) {
            return false
        }

        return startsWithQuantityOrBullet(trimmed)
    }

    private fun hasUpcomingIngredientLine(lines: List<String>, startIndex: Int): Boolean {
        var checked = 0
        var i = startIndex + 1
        while (i < lines.size && checked < 2) {
            val line = lines[i].trim()
            if (line.isBlank() || isNoiseLine(line) || URL_REGEX.matches(line)) {
                i++
                continue
            }
            if (looksLikeIngredientLine(line)) {
                return true
            }
            // Allow skipping a single lowercase wrapped continuation line
            if (line.first().isLowerCase() && checked == 0) {
                i++
                checked++
                continue
            }
            return false
        }
        return false
    }

    private fun extractTitleFromText(plainText: String): String {
        val lines = plainText.lines().map { it.trim() }.filter { it.isNotBlank() }
        return extractTitleLines(lines).first
    }

    private fun isNoiseLine(line: String): Boolean {
        val trimmed = line.trim()
        return NOISE_LINE_REGEXES.any { it.containsMatchIn(trimmed) }
    }

    internal fun cleanStepPrefix(line: String, stripSpaceNumbered: Boolean = false): String {
        var cleaned = line
            .replace(EXPLICIT_STEP_REGEX, "")
            .replace(STEP_WORD_REGEX, "")
            .trim()
        if (stripSpaceNumbered) {
            val m = SPACE_NUMBERED_STEP_REGEX.matchEntire(cleaned)
            if (m != null) {
                val stepNum = m.groupValues[1].toIntOrNull()
                val firstWord = m.groupValues[2]
                if (stepNum != null && stepNum in 1..30 && !isRecognizedMeasurementToken(firstWord)) {
                    cleaned = "${m.groupValues[2]}${m.groupValues[3]}".trim()
                }
            }
        }
        return cleaned
    }

    private fun isSpaceNumberedMethodStep(line: String, inMethodsSection: Boolean): Boolean {
        val m = SPACE_NUMBERED_STEP_REGEX.matchEntire(line.trim()) ?: return false
        val stepNum = m.groupValues[1].toIntOrNull() ?: return false
        if (stepNum !in 1..30) return false
        val firstWord = m.groupValues[2]
        if (isRecognizedMeasurementToken(firstWord)) return false
        val firstWordLower = firstWord.lowercase()
        val startsWithStepWord = firstWordLower == "to" ||
            INSTRUCTION_VERBS.any { it == firstWordLower || it.startsWith("$firstWordLower ") }
        return inMethodsSection || startsWithStepWord
    }

    private fun roundToTwoDecimals(value: Float): Float {
        return (value * 100f).roundToInt() / 100f
    }

    /**
     * Parses ingredients, amounts, units, dividers, portions, equipment, and methods locally from raw recipe text.
     */
    internal fun parseRecipeTextLocally(
        plainText: String,
        config: RecipePromptConfig = RecipePromptConfig()
    ): String {
        val url = extractFirstUrl(plainText)
        val allLines = plainText.lines().map { it.trim() }

        val (title, titleIndices, skipBeforeIndex) = findTitleAndIntroCutoff(allLines, config.ignoreNonRecipeText)

        var inMethodsSection = false
        var hasSeenNumberedSteps = false
        var inCooksNote = false
        var sawBlankLineSinceLastStep = false
        var currentDividerTitle: String? = null
        var portionValue = extractPortionValueFromText(plainText)
        val portionUnit = "portion"

        val mainIngredients = mutableListOf<JsonObject>()
        val dividerOrder = mutableListOf<String>()
        val dividerIngredientsMap = mutableMapOf<String, MutableList<JsonObject>>()
        val methodSteps = mutableListOf<String>()

        fun activeIngredientsList(): MutableList<JsonObject> {
            return if (currentDividerTitle != null && config.extractDividers) {
                dividerIngredientsMap.getOrPut(currentDividerTitle!!) { mutableListOf() }
            } else {
                mainIngredients
            }
        }

        // Detect whether the methods region uses blank lines to separate paragraphs
        val hasBlankLinesAfterTitle = allLines
            .drop(skipBeforeIndex)
            .dropWhile { !looksLikeStartOfMethods(it) }
            .any { it.isBlank() }

        for ((index, rawLine) in allLines.withIndex()) {
            if (index < skipBeforeIndex) continue
            if (index in titleIndices) continue

            if (rawLine.isBlank()) {
                if (inCooksNote) {
                    inCooksNote = false
                }
                if (inMethodsSection) {
                    sawBlankLineSinceLastStep = true
                }
                continue
            }

            if (URL_REGEX.matches(rawLine)) continue

            // Always extract portion even from combined metadata or end of a method paragraph
            PORTION_EXTRACT_REGEX.find(rawLine)?.let { match ->
                portionValue = parseQuantity(match.groupValues[1])
            }

            if (config.ignoreNonRecipeText && COOKS_NOTE_REGEX.containsMatchIn(rawLine)) {
                inCooksNote = true
                continue
            }
            if (inCooksNote) {
                continue
            }

            if (config.ignoreNonRecipeText && isNoiseLine(rawLine)) {
                continue
            }

            val lower = rawLine.lowercase()

            // Standalone portion line
            if (lower.startsWith("serves") || lower.startsWith("servings") ||
                lower.startsWith("portion") || lower.startsWith("yield") || lower.startsWith("makes ")
            ) {
                continue
            }

            // Detect method headers
            if (lower.startsWith("method") || lower.startsWith("instruction") ||
                lower.startsWith("direction") || lower.startsWith("steps") ||
                lower.startsWith("preparation") || lower.startsWith("how to make")
            ) {
                inMethodsSection = true
                sawBlankLineSinceLastStep = true
                currentDividerTitle = null
                continue
            }

            // Detect main ingredients header
            if (lower.startsWith("ingredient")) {
                inMethodsSection = false
                currentDividerTitle = null
                continue
            }

            // Skip explicit equipment section header if present
            if (lower.startsWith("equipment") && lower.length <= 20) {
                continue
            }

            // Detect divider / sub-section headers (e.g. "For the sauce:", "TO FINISH")
            if (!inMethodsSection && config.extractDividers) {
                val dividerTitle = parseDividerHeaderTitle(rawLine)
                if (dividerTitle != null) {
                    currentDividerTitle = dividerTitle
                    if (dividerTitle !in dividerOrder) {
                        dividerOrder.add(dividerTitle)
                        dividerIngredientsMap[dividerTitle] = mutableListOf()
                    }
                    continue
                }
            }

            val strippedLine = rawLine.replace(BULLET_PREFIX_REGEX, "").trim()
            if (strippedLine.isBlank()) continue
            val strippedLower = strippedLine.lowercase()

            val isPunctuatedStep = EXPLICIT_STEP_REGEX.containsMatchIn(strippedLine) ||
                STEP_WORD_REGEX.containsMatchIn(strippedLine)
            val isSpaceStep = isSpaceNumberedMethodStep(strippedLine, inMethodsSection)
            val isExplicitStep = isPunctuatedStep || isSpaceStep

            // Only treat an unnumbered verb line as starting methods if it begins with an uppercase letter
            // (so lowercase ingredient continuations like "cut into 4cm cubes" never trigger methods!)
            val startsWithUppercaseVerb = strippedLine.first().isUpperCase() && INSTRUCTION_VERBS.any { verb ->
                strippedLower == verb || strippedLower.startsWith("$verb ") || strippedLower.startsWith("$verb,")
            }

            // Recover if a methods column appeared before an ingredients column in OCR output
            if (inMethodsSection && !isExplicitStep && looksLikeIngredientLine(rawLine) && hasUpcomingIngredientLine(allLines, index)) {
                inMethodsSection = false
                hasSeenNumberedSteps = false
            }

            if (inMethodsSection || isExplicitStep || startsWithUppercaseVerb) {
                inMethodsSection = true
                if (isExplicitStep) {
                    hasSeenNumberedSteps = true
                }
                var cleanedStep = cleanStepPrefix(strippedLine, stripSpaceNumbered = isSpaceStep)
                cleanedStep = cleanedStep.replace(TRAILING_SERVES_REGEX, "").trim()
                if (cleanedStep.isNotBlank()) {
                    val startsLabeledParagraph = Regex("""^[A-Z][A-Z\s]{2,20}:\s""").containsMatchIn(cleanedStep)
                    val shouldMerge = !isExplicitStep &&
                        !startsLabeledParagraph &&
                        methodSteps.isNotEmpty() &&
                        (
                            hasSeenNumberedSteps ||
                                (hasBlankLinesAfterTitle && !sawBlankLineSinceLastStep) ||
                                cleanedStep.first().isLowerCase()
                            )
                    if (shouldMerge) {
                        val lastIdx = methodSteps.lastIndex
                        methodSteps[lastIdx] = "${methodSteps[lastIdx]} $cleanedStep"
                    } else {
                        methodSteps.add(cleanedStep)
                    }
                    sawBlankLineSinceLastStep = false
                }
            } else {
                val targetList = activeIngredientsList()
                val hasNoLeadingQty = !startsWithQuantityOrBullet(rawLine)
                val prevName = targetList.lastOrNull()?.get("name")?.asStringOrNull().orEmpty()

                if (hasNoLeadingQty && targetList.isNotEmpty() && looksLikeWrappedContinuation(prevName, strippedLine)) {
                    val prev = targetList.last()
                    targetList[targetList.lastIndex] = buildJsonObject {
                        put("name", "$prevName $strippedLine".trim())
                        put("value", prev["value"] ?: JsonPrimitive(1f))
                        put("measurement", prev["measurement"] ?: JsonPrimitive("item"))
                    }
                } else {
                    targetList.add(parseIngredientLine(strippedLine))
                }
            }
        }

        val equipmentsArray = buildJsonArray {
            if (config.detectEquipment) {
                val detected = mutableSetOf<String>()
                val fullTextLower = plainText.lowercase()
                for ((keyword, displayName) in EQUIPMENT_KEYWORDS) {
                    if (fullTextLower.contains(keyword) && detected.add(displayName)) {
                        add(buildJsonObject { put("name", displayName) })
                    }
                }
            }
        }

        val dividersArray = buildJsonArray {
            if (config.extractDividers) {
                for (divTitle in dividerOrder) {
                    val items = dividerIngredientsMap[divTitle].orEmpty()
                    if (items.isNotEmpty()) {
                        add(buildJsonObject {
                            put("title", divTitle)
                            put("ingredients", JsonArray(items))
                        })
                    }
                }
            }
        }

        val root = buildJsonObject {
            put("title", title)
            put("url", url)
            put("portion", buildJsonObject {
                put("value", if (portionValue > 0f) roundToTwoDecimals(portionValue) else 1f)
                put("measurement", portionUnit)
            })
            put("ingredients", JsonArray(mainIngredients))
            put("dividers", dividersArray)
            put("methods", buildJsonArray {
                for (step in methodSteps) {
                    add(buildJsonObject { put("value", step) })
                }
            })
            put("equipments", equipmentsArray)
        }

        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    internal fun parseIngredientLine(rawLine: String): JsonObject {
        var line = normalizeUnicodeFractions(rawLine.replace(BULLET_PREFIX_REGEX, "").trim())
        var isToTaste = false

        val toTasteRegex = Regex("""\bto\s+taste\b""", RegexOption.IGNORE_CASE)
        if (toTasteRegex.containsMatchIn(line)) {
            isToTaste = true
            line = line.replace(toTasteRegex, "").trim().trimEnd(',', ';', '-').trim()
        }

        val qtyRegex = Regex("""^(\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?(?:\s*[-–]\s*\d+(?:[.,]\d+)?)?)\s*(.*)$""")
        val qtyMatch = qtyRegex.matchEntire(line)

        if (qtyMatch != null) {
            val rawQty = qtyMatch.groupValues[1].trim()
            val remainder = qtyMatch.groupValues[2].trim()
            val value = roundToTwoDecimals(parseQuantity(rawQty))

            val parts = remainder.split(Regex("""\s+"""), limit = 2)
            val firstToken = parts.getOrNull(0)?.trim().orEmpty()
            val rest = parts.getOrNull(1)?.trim().orEmpty()

            return if (firstToken.isNotEmpty() && isStrippableUnitToken(firstToken) && rest.isNotEmpty()) {
                val unit = matchMeasurement(firstToken)
                buildJsonObject {
                    put("name", rest.removePrefix("of ").trim().ifBlank { remainder })
                    put("value", value)
                    put("measurement", if (isToTaste) "to taste" else unit)
                }
            } else {
                // Keep descriptive count/container words (e.g. "bunch", "bulbs", "pkt") inside the ingredient name
                buildJsonObject {
                    put("name", remainder.ifBlank { line })
                    put("value", value)
                    put("measurement", if (isToTaste) "to taste" else "item")
                }
            }
        }

        val qualitativeRegex = Regex("""^(a\s+)?(pinch|dash)\s+(of\s+)?(.+)$""", RegexOption.IGNORE_CASE)
        val qualMatch = qualitativeRegex.matchEntire(line)
        if (qualMatch != null) {
            return buildJsonObject {
                put("name", qualMatch.groupValues[4].trim())
                put("value", 1f)
                put("measurement", "to taste")
            }
        }

        return buildJsonObject {
            put("name", line.ifBlank { rawLine.trim() })
            put("value", 1f)
            put("measurement", if (isToTaste || isStandaloneSeasoning(line)) "to taste" else "item")
        }
    }

    private fun looksLikeStartOfMethods(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isBlank()) return false
        val lower = trimmed.lowercase()
        if (lower.startsWith("method") || lower.startsWith("instruction") ||
            lower.startsWith("direction") || lower.startsWith("steps") ||
            lower.startsWith("preparation") || lower.startsWith("how to make")
        ) {
            return true
        }
        val stripped = trimmed.replace(BULLET_PREFIX_REGEX, "").trim()
        if (EXPLICIT_STEP_REGEX.containsMatchIn(stripped) || STEP_WORD_REGEX.containsMatchIn(stripped)) return true
        if (isSpaceNumberedMethodStep(stripped, inMethodsSection = false)) return true
        val strippedLower = stripped.lowercase()
        return stripped.first().isUpperCase() && INSTRUCTION_VERBS.any { verb ->
            strippedLower == verb || strippedLower.startsWith("$verb ") || strippedLower.startsWith("$verb,")
        }
    }

    internal fun normalizeUnicodeFractions(input: String): String {
        val sb = StringBuilder(input.length + 8)
        for (c in input) {
            val replacement = UNICODE_FRACTIONS[c]
            if (replacement != null) {
                sb.append(replacement)
            } else {
                sb.append(c)
            }
        }
        return sb.toString().replace(Regex("""\s{2,}"""), " ").trim()
    }

    internal fun isStrippableUnitToken(token: String): Boolean {
        val trimmed = token.trim().trimEnd('.')
        if (trimmed == "T" || trimmed == "t") return true
        return trimmed.lowercase() in STRIPPABLE_UNIT_TOKENS_LOWER
    }

    internal fun isRecognizedMeasurementToken(token: String): Boolean {
        val trimmed = token.trim().trimEnd('.')
        if (trimmed == "T" || trimmed == "t") return true
        return trimmed.lowercase() in RECOGNIZED_UNIT_TOKENS_LOWER
    }

    internal fun parseQuantity(raw: String): Float {
        val normalized = normalizeUnicodeFractions(raw)
        if (normalized.isBlank()) return 1f

        val rangeParts = normalized.split(Regex("""\s*[-–]\s*|\s+to\s+""", RegexOption.IGNORE_CASE))
        val target = rangeParts.firstOrNull()?.trim() ?: normalized

        val mixedMatch = Regex("""^(\d+)\s+(\d+)/(\d+)$""").matchEntire(target)
        if (mixedMatch != null) {
            val whole = mixedMatch.groupValues[1].toFloatOrNull() ?: 0f
            val num = mixedMatch.groupValues[2].toFloatOrNull() ?: 0f
            val den = mixedMatch.groupValues[3].toFloatOrNull() ?: 1f
            return if (den != 0f) whole + (num / den) else whole
        }

        if (target.contains("/")) {
            val parts = target.split("/")
            if (parts.size == 2) {
                val num = parts[0].trim().toFloatOrNull()
                val den = parts[1].trim().toFloatOrNull()
                if (num != null && den != null && den != 0f) {
                    return num / den
                }
            }
        }

        val numericText = target.replace(',', '.')
        numericText.toFloatOrNull()?.let { return it }

        val numMatch = Regex("""\d+(?:\.\d+)?""").find(numericText)
        return numMatch?.value?.toFloatOrNull() ?: 1f
    }

    internal fun matchMeasurement(unit: String): String {
        val trimmed = unit.trim().trimEnd('.')
        if (trimmed == "T") return "tbsp"
        if (trimmed == "t") return "tsp"

        return when (trimmed.lowercase()) {
            "g", "gram", "grams", "gr", "gm", "gms" -> "g"
            "kg", "kilogram", "kilograms", "kilo", "kilos" -> "kg"
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "mL"
            "l", "liter", "liters", "litre", "litres" -> "L"
            "tbsp", "tbs", "tb", "tablespoon", "tablespoons" -> "tbsp"
            "tsp", "teaspoon", "teaspoons" -> "tsp"
            "cup", "cups", "c" -> "cup"
            "can", "cans", "tin", "tins" -> "can"
            "bottle", "bottles" -> "bottle"
            "to taste", "pinch", "pinches", "dash", "dashes", "as needed" -> "to taste"
            "item", "items", "piece", "pieces", "pc", "pcs", "whole" -> "item"
            else -> "item"
        }
    }

    internal fun normalizePortionMeasurement(raw: String): String {
        return when (raw.trim().lowercase()) {
            "day", "days" -> "day"
            "portion", "portions", "serving", "servings", "serve", "serves", "people", "person", "" -> "portion"
            "g", "gram", "grams" -> "gram"
            "kg", "kilogram", "kilograms" -> "kg"
            "bar", "bars" -> "bar"
            "item", "items", "piece", "pieces", "cookie", "cookies", "muffin", "muffins" -> "item"
            "ml", "milliliter", "milliliters" -> "mL"
            "l", "liter", "liters" -> "L"
            else -> "portion"
        }
    }
}

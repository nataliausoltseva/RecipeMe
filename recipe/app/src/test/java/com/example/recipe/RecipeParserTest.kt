package com.example.recipe

import com.example.recipe.helpers.DEFAULT_PROMPT_TEMPLATE
import com.example.recipe.helpers.RecipeParser
import com.example.recipe.helpers.RecipePromptConfig
import com.example.recipe.helpers.RecipeSourcePreset
import com.example.recipe.helpers.TextBlockBox
import com.example.recipe.helpers.UnitPreference
import com.example.recipe.helpers.buildRecipePrompt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeParserTest {

    private val parser = RecipeParser()
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    @Test
    fun matchMeasurement_handlesAllAllowedAndAliases() {
        assertEquals("g", parser.matchMeasurement("g"))
        assertEquals("g", parser.matchMeasurement("grams"))
        assertEquals("g", parser.matchMeasurement("gr"))
        assertEquals("kg", parser.matchMeasurement("kg"))
        assertEquals("kg", parser.matchMeasurement("kilograms"))
        assertEquals("mL", parser.matchMeasurement("ml"))
        assertEquals("mL", parser.matchMeasurement("milliliters"))
        assertEquals("L", parser.matchMeasurement("L"))
        assertEquals("L", parser.matchMeasurement("litres"))
        assertEquals("tbsp", parser.matchMeasurement("tbsp"))
        assertEquals("tbsp", parser.matchMeasurement("tablespoons"))
        assertEquals("tbsp", parser.matchMeasurement("T."))
        assertEquals("tsp", parser.matchMeasurement("tsp"))
        assertEquals("tsp", parser.matchMeasurement("teaspoon"))
        assertEquals("tsp", parser.matchMeasurement("t."))
        assertEquals("cup", parser.matchMeasurement("cups"))
        assertEquals("cup", parser.matchMeasurement("c."))
        assertEquals("can", parser.matchMeasurement("tins"))
        assertEquals("bottle", parser.matchMeasurement("bottles"))
        assertEquals("to taste", parser.matchMeasurement("to taste"))
        assertEquals("to taste", parser.matchMeasurement("pinch"))
        assertEquals("item", parser.matchMeasurement("unknownunit"))
    }

    @Test
    fun parseQuantity_handlesDecimalsFractionsUnicodeAndRanges() {
        assertEquals(2f, parser.parseQuantity("2"), 0.001f)
        assertEquals(1.5f, parser.parseQuantity("1.5"), 0.001f)
        assertEquals(1.5f, parser.parseQuantity("1,5"), 0.001f)
        assertEquals(0.5f, parser.parseQuantity("1/2"), 0.001f)
        assertEquals(1.5f, parser.parseQuantity("1 1/2"), 0.001f)
        assertEquals(0.5f, parser.parseQuantity("½"), 0.001f)
        assertEquals(1.5f, parser.parseQuantity("1½"), 0.001f)
        assertEquals(2.75f, parser.parseQuantity("2¾"), 0.001f)
        assertEquals(2f, parser.parseQuantity("2-3"), 0.001f)
        assertEquals(4f, parser.parseQuantity("4–6"), 0.001f)
        assertEquals(1f, parser.parseQuantity(""), 0.001f)
    }

    @Test
    fun extractJsonObject_handlesFencesAndPreamble() {
        assertEquals("""{"title":"Cake"}""", parser.extractJsonObject("""{"title":"Cake"}"""))

        val fenced = """
            Here is your parsed recipe:
            ```json
            {"title": "Pasta", "ingredients": [{"name": "Salt", "value": 1, "measurement": "to taste"}]}
            ```
            Hope that helps!
        """.trimIndent()
        val extracted = parser.extractJsonObject(fenced)
        assertNotNull(extracted)
        val obj = json.parseToJsonElement(extracted!!).jsonObject
        assertEquals("Pasta", obj["title"]?.jsonPrimitive?.content)

        assertNull(parser.extractJsonObject("No JSON here at all"))
        assertNull(parser.extractJsonObject("""{"title": "Truncated", "ingredients": [{"name": "Flour"""))
        assertNull(parser.sanitizeRecipeJson("""{"title": "Broken""", "Fallback"))
    }

    @Test
    fun sanitizeRecipeJson_preservesGramAndToTasteAndCoercesStrings() {
        val raw = """
            {
              "title": "Roasted Carrots",
              "portion": { "value": "4-6", "measurement": "servings" },
              "ingredients": [
                { "name": "Carrots", "value": "500", "measurement": "g" },
                { "name": "Sea salt", "value": "1", "measurement": "to taste" }
              ],
              "dividers": [
                {
                  "title": "For the glaze",
                  "ingredients": [
                    { "name": "Honey", "value": "1 1/2", "measurement": "tablespoons" }
                  ]
                }
              ],
              "methods": ["1. Preheat oven to 200C.", { "value": "Step 2: Roast for 25 minutes." }],
              "equipments": ["Baking tray", { "name": "Baking tray" }, { "name": "Mixing bowl" }]
            }
        """.trimIndent()

        val sanitized = parser.sanitizeRecipeJson(raw, "Fallback Title")
        assertNotNull(sanitized)
        val root = json.parseToJsonElement(sanitized!!).jsonObject

        assertEquals("Roasted Carrots", root["title"]?.jsonPrimitive?.content)
        assertEquals(4f, root["portion"]!!.jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("portion", root["portion"]!!.jsonObject["measurement"]!!.jsonPrimitive.content)

        val ings = root["ingredients"]!!.jsonArray
        assertEquals("g", ings[0].jsonObject["measurement"]!!.jsonPrimitive.content)
        assertEquals(500f, ings[0].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("to taste", ings[1].jsonObject["measurement"]!!.jsonPrimitive.content)

        val dividers = root["dividers"]!!.jsonArray
        assertEquals(1, dividers.size)
        assertEquals("For the glaze", dividers[0].jsonObject["title"]!!.jsonPrimitive.content)
        val divIng = dividers[0].jsonObject["ingredients"]!!.jsonArray[0].jsonObject
        assertEquals(1.5f, divIng["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("tbsp", divIng["measurement"]!!.jsonPrimitive.content)

        val methods = root["methods"]!!.jsonArray
        assertEquals("Preheat oven to 200C.", methods[0].jsonObject["value"]!!.jsonPrimitive.content)
        assertEquals("Roast for 25 minutes.", methods[1].jsonObject["value"]!!.jsonPrimitive.content)

        val eq = root["equipments"]!!.jsonArray
        assertEquals(2, eq.size)
    }

    @Test
    fun parseRecipeTextLocally_handlesCookbookDividersAttachedUnitsAndAdjectives() {
        val text = """
            Lemon Tart
            Serves 6
            Ingredients:
            For the crust:
            200g plain flour
            2 large eggs
            Salt and pepper to taste
            For the filling:
            150mL lemon juice
            Method:
            1. Mix the crust in a mixing bowl.
            2. Bake in a baking tray for 20 minutes.
        """.trimIndent()

        val result = parser.parseRecipeTextLocally(text, RecipePromptConfig(preset = RecipeSourcePreset.JOURNAL_COOKBOOK))
        val root = json.parseToJsonElement(result).jsonObject

        assertEquals("Lemon Tart", root["title"]!!.jsonPrimitive.content)
        assertEquals(6f, root["portion"]!!.jsonObject["value"]!!.jsonPrimitive.float, 0.001f)

        val dividers = root["dividers"]!!.jsonArray
        assertEquals(2, dividers.size)
        assertEquals("For the crust", dividers[0].jsonObject["title"]!!.jsonPrimitive.content)

        val crustIngs = dividers[0].jsonObject["ingredients"]!!.jsonArray
        assertEquals("plain flour", crustIngs[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(200f, crustIngs[0].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("g", crustIngs[0].jsonObject["measurement"]!!.jsonPrimitive.content)

        assertEquals("large eggs", crustIngs[1].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(2f, crustIngs[1].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("item", crustIngs[1].jsonObject["measurement"]!!.jsonPrimitive.content)

        assertEquals("Salt and pepper", crustIngs[2].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("to taste", crustIngs[2].jsonObject["measurement"]!!.jsonPrimitive.content)

        val eqNames = root["equipments"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue(eqNames.contains("Mixing bowl"))
        assertTrue(eqNames.contains("Baking tray"))
    }

    @Test
    fun parseRecipeTextLocally_stripsWebsiteNoiseAndParsesBulletsAndUnicodeFractions() {
        val text = """
            Jump to Recipe
            Fluffy Pancakes
            https://example.com/pancakes
            Prep time: 10 mins
            Calories: 350
            ▢ 1½ cups milk
            • 2 tbsp butter
            Instructions:
            1. Whisk ingredients in a mixing bowl.
        """.trimIndent()

        val result = parser.parseRecipeTextLocally(text, RecipePromptConfig(preset = RecipeSourcePreset.WEBSITE_BLOG))
        val root = json.parseToJsonElement(result).jsonObject

        assertEquals("Fluffy Pancakes", root["title"]!!.jsonPrimitive.content)
        assertEquals("https://example.com/pancakes", root["url"]!!.jsonPrimitive.content)

        val ings = root["ingredients"]!!.jsonArray
        assertEquals(2, ings.size)
        assertEquals("milk", ings[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(1.5f, ings[0].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("cup", ings[0].jsonObject["measurement"]!!.jsonPrimitive.content)
        assertEquals("butter", ings[1].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("tbsp", ings[1].jsonObject["measurement"]!!.jsonPrimitive.content)
    }

    @Test
    fun parseRecipeTextLocally_respectsToggleFlags() {
        val text = """
            Quick Salad
            Jump to Recipe
            For the dressing:
            2 tbsp olive oil
            Method:
            1. Toss in a mixing bowl.
        """.trimIndent()

        val config = RecipePromptConfig(
            extractDividers = false,
            detectEquipment = false,
            ignoreNonRecipeText = false
        )
        val root = json.parseToJsonElement(parser.parseRecipeTextLocally(text, config)).jsonObject

        assertEquals(0, root["dividers"]!!.jsonArray.size)
        assertEquals(0, root["equipments"]!!.jsonArray.size)
        assertTrue(root["ingredients"]!!.jsonArray.size >= 2)
    }

    @Test
    fun buildRecipePrompt_appliesPresetUnitsCustomInstructionsAndTemplateSafety() {
        val config = RecipePromptConfig(
            preset = RecipeSourcePreset.JOURNAL_COOKBOOK,
            unitPreference = UnitPreference.PREFER_METRIC,
            customInstructions = "Translate Norwegian headers to English.",
            customPromptTemplate = ""
        )
        val prompt = buildRecipePrompt("200g mel", config)
        assertTrue(prompt.contains("Journal / Book"))
        assertTrue(prompt.contains("Metric (g, mL)"))
        assertTrue(prompt.contains("Translate Norwegian headers to English."))
        assertTrue(prompt.contains("200g mel"))
        assertFalse(prompt.contains("{{INSTRUCTIONS}}"))
        assertFalse(prompt.contains("{{SCHEMA}}"))
        assertFalse(prompt.contains("{{RECIPE_TEXT}}"))

        // Custom template missing placeholders still safely appends them
        val customConfig = config.copy(customPromptTemplate = "Parse this carefully:")
        val customPrompt = buildRecipePrompt("1 cup sugar", customConfig)
        assertTrue(customPrompt.startsWith("Parse this carefully:"))
        assertTrue(customPrompt.contains("1 cup sugar"))
        assertTrue(customPrompt.contains("JSON format:"))
        assertTrue(customPrompt.contains("Instructions:"))

        assertTrue(DEFAULT_PROMPT_TEMPLATE.contains("{{RECIPE_TEXT}}"))
    }

    @Test
    fun determineCorrectiveRotationDegrees_mapsDominantLineAngle() {
        assertEquals(0, parser.determineCorrectiveRotationDegrees(emptyList()))
        assertEquals(0, parser.determineCorrectiveRotationDegrees(listOf(2f to 40, -3f to 30)))
        // Sideways photo with text reading downward (+90 deg CW) -> rotate 270 CW (90 CCW) to make upright
        assertEquals(270, parser.determineCorrectiveRotationDegrees(listOf(89f to 50, 91f to 40, 0f to 5)))
        // Sideways photo with text reading upward (-90 deg CW) -> rotate 90 CW to make upright
        assertEquals(90, parser.determineCorrectiveRotationDegrees(listOf(-88f to 50, -92f to 30)))
        // Upside down photo (+/-180 deg) -> rotate 180
        assertEquals(180, parser.determineCorrectiveRotationDegrees(listOf(179f to 40, -178f to 40)))
    }

    @Test
    fun orderTextBlockBoxes_twoColumnNoDuplicatesNearCenter() {
        val blocks = listOf(
            TextBlockBox("Roast leg of lamb with tomatoes", left = 40, top = 20, right = 920, bottom = 90),
            TextBlockBox("2.5kg leg of lamb", left = 40, top = 220, right = 515, bottom = 260),
            TextBlockBox("2 bulbs garlic", left = 40, top = 160, right = 510, bottom = 200),
            TextBlockBox("2 Place remaining rosemary", left = 490, top = 220, right = 940, bottom = 320),
            TextBlockBox("1 Preheat oven", left = 490, top = 140, right = 940, bottom = 210)
        )

        val ordered = parser.orderTextBlockBoxes(blocks, imageWidth = 1000)
        assertEquals(
            listOf(
                "Roast leg of lamb with tomatoes",
                "2 bulbs garlic",
                "2.5kg leg of lamb",
                "1 Preheat oven",
                "2 Place remaining rosemary"
            ),
            ordered
        )
        assertEquals(ordered.distinct().size, ordered.size)
    }

    @Test
    fun parseRecipeTextLocally_roastLegOfLambMagazineRegression() {
        val text = """
            Roast leg of lamb
            with tomatoes
            PREP 10 mins + standing
            COOK 1 hr 30 mins SERVES 15
            2 lemons
            1 bunch rosemary
            ½ cup extra virgin olive oil
            2 bulbs garlic, cut in half
            horizontally
            2.5kg leg of lamb
            500g cocktail truss tomatoes
            1 pkt cos hearts lettuce, leaves
            separated, roughly chopped
            ⅓ cup frozen peas, blanched
            130g Woolworths creamy feta
            ½ bunch mint, leaves picked
            1 Preheat oven to 200°C/180°C
            fan-forced. Zest and juice 1 lemon.
            Strip leaves off 1 rosemary sprig,
            then finely chop leaves. Combine
            with zest, lemon juice and ¼ cup
            oil in a small bowl.
            2 Place remaining rosemary and
            garlic in centre of a large, deep
            roasting pan. Place lamb on top
            and coat with half of the marinade.
            Season well and cook for 1 hour.
            3 Add tomatoes to pan. Drizzle
            with 1 tbs oil and season well.
            Cook for a further 30 minutes
            or until lamb is cooked to your
            liking and tomatoes are blistered.
            Remove pan from oven, cover
            loosely with foil, and allow
            to rest for 15 minutes.
            4 To make pea salad, combine
            lettuce, peas, feta and mint in a
            bowl. Drizzle with 2 tbs oil and
            season. Cut remaining lemon
            into cheeks. Drizzle remaining
            marinade over lamb. Serve with
            lemon cheeks and salad.
        """.trimIndent()

        val root = json.parseToJsonElement(
            parser.parseRecipeTextLocally(text, RecipePromptConfig(preset = RecipeSourcePreset.JOURNAL_COOKBOOK))
        ).jsonObject

        assertEquals("Roast leg of lamb with tomatoes", root["title"]!!.jsonPrimitive.content)
        assertEquals(15f, root["portion"]!!.jsonObject["value"]!!.jsonPrimitive.float, 0.001f)

        val ings = root["ingredients"]!!.jsonArray
        assertEquals(10, ings.size)

        val lambMatches = ings.filter { it.jsonObject["name"]!!.jsonPrimitive.content.contains("leg of lamb", ignoreCase = true) }
        assertEquals(1, lambMatches.size)
        assertEquals(2.5f, lambMatches[0].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("kg", lambMatches[0].jsonObject["measurement"]!!.jsonPrimitive.content)

        val garlicIng = ings.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("garlic", ignoreCase = true) }.jsonObject
        assertEquals("bulbs garlic, cut in half horizontally", garlicIng["name"]!!.jsonPrimitive.content)
        assertEquals(2f, garlicIng["value"]!!.jsonPrimitive.float, 0.001f)

        val lettuceIng = ings.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("lettuce", ignoreCase = true) }.jsonObject
        assertEquals("pkt cos hearts lettuce, leaves separated, roughly chopped", lettuceIng["name"]!!.jsonPrimitive.content)

        val peasIng = ings.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("peas", ignoreCase = true) }.jsonObject
        assertEquals(0.33f, peasIng["value"]!!.jsonPrimitive.float, 0.01f)
        assertEquals("cup", peasIng["measurement"]!!.jsonPrimitive.content)

        val methods = root["methods"]!!.jsonArray
        assertEquals(4, methods.size)
        assertTrue(methods[0].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Preheat oven"))
        assertTrue(methods[1].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Place remaining rosemary"))
        assertTrue(methods[2].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Add tomatoes to pan"))
        assertTrue(methods[3].jsonObject["value"]!!.jsonPrimitive.content.startsWith("To make pea salad"))
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("5kg leg of lamb", ignoreCase = true) })

        val eqNames = root["equipments"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue(eqNames.contains("Roasting pan"))
    }

    @Test
    fun parseRecipeTextLocally_decimalIngredientNeverTreatedAsMethodStep() {
        val text = """
            Simple Stew
            2.5kg leg of lamb
            1.5 cup milk
            Method:
            1. Cook slowly.
        """.trimIndent()

        val root = json.parseToJsonElement(parser.parseRecipeTextLocally(text)).jsonObject
        val ings = root["ingredients"]!!.jsonArray
        val methods = root["methods"]!!.jsonArray

        assertEquals(2, ings.size)
        assertEquals(2.5f, ings[0].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("kg", ings[0].jsonObject["measurement"]!!.jsonPrimitive.content)
        assertEquals(1.5f, ings[1].jsonObject["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("cup", ings[1].jsonObject["measurement"]!!.jsonPrimitive.content)
        assertEquals(1, methods.size)
        assertEquals("Cook slowly.", methods[0].jsonObject["value"]!!.jsonPrimitive.content)
    }

    @Test
    fun orderTextBlockBoxes_offCenterTwoColumnMagazine() {
        // Simulates the user's photo once rotated upright: large left margin, gutter at x~610 (not 500)
        val blocks = listOf(
            TextBlockBox("1 Preheat oven to 200C", left = 620, top = 120, right = 890, bottom = 260),
            TextBlockBox("Roast leg of lamb\nwith tomatoes", left = 320, top = 140, right = 600, bottom = 210),
            TextBlockBox("PREP 10 mins\nCOOK1 hr 30 mins SERVES 15", left = 320, top = 220, right = 600, bottom = 260),
            TextBlockBox("2.5kg leg of lamb", left = 320, top = 280, right = 600, bottom = 310),
            TextBlockBox("2 Place remaining rosemary", left = 620, top = 280, right = 890, bottom = 360)
        )

        val ordered = parser.orderTextBlockBoxes(blocks, imageWidth = 1000)
        assertEquals(
            listOf(
                "Roast leg of lamb\nwith tomatoes",
                "PREP 10 mins\nCOOK1 hr 30 mins SERVES 15",
                "2.5kg leg of lamb",
                "1 Preheat oven to 200C",
                "2 Place remaining rosemary"
            ),
            ordered
        )
        assertEquals(ordered.distinct().size, ordered.size)
    }

    @Test
    fun parseRecipeTextLocally_handlesNoSpaceCookMetadataAndMethodsFirst() {
        val text = """
            1 Preheat oven to 200°C/180°C
            fan-forced. Zest and juice 1 lemon.
            2 Place remaining rosemary and
            garlic in a roasting pan.
            3 Add tomatoes to pan.
            4 To make pea salad, combine
            lettuce, peas, feta and mint.
            Roast leg of lamb
            with tomatoes
            PREP 10 mins + standing
            COOK1 hr 30 mins SERVES 15
            2 lemons
            1 bunch rosemary
            2.5kg leg of lamb
            500g cocktail truss tomatoes
        """.trimIndent()

        val root = json.parseToJsonElement(
            parser.parseRecipeTextLocally(text, RecipePromptConfig(preset = RecipeSourcePreset.JOURNAL_COOKBOOK))
        ).jsonObject

        assertEquals("Roast leg of lamb with tomatoes", root["title"]!!.jsonPrimitive.content)
        assertEquals(15f, root["portion"]!!.jsonObject["value"]!!.jsonPrimitive.float, 0.001f)

        val ings = root["ingredients"]!!.jsonArray
        assertEquals(4, ings.size)
        val lamb = ings.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("leg of lamb") }.jsonObject
        assertEquals(2.5f, lamb["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("kg", lamb["measurement"]!!.jsonPrimitive.content)

        val methods = root["methods"]!!.jsonArray
        assertEquals(4, methods.size)
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("PREP", ignoreCase = true) })
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("COOK", ignoreCase = true) })
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("leg of lamb", ignoreCase = true) })
    }

    @Test
    fun parseRecipeTextLocally_dishMagazineBeefGiouvetsiRegression() {
        val text = """
            times will then differ.
            I was raised by Greek Cypriot parents. On return to NZ after cheffing overseas
            I opened my beloved restaurant Oikos in Miramar, Wellington, nine years ago, drawing
            inspiration from my cultural heritage using both Greek and NZ produce to produce
            a mix of modern and traditional dishes designed to warm the soul.
            At Oikos we encourage sharing dishes like this that are simple, unsophisticated food
            full of flavour. The ancient Greek word Oikos translates to family, house and home and
            that's exactly how we make people feel at Oikos, at home in our home.

            Beef Giouvetsi
            by Theo Papouis

            2 tablespoons extra virgin olive oil
            800 grams beef chuck steak,
            cut into 4cm cubes
            1 carrot, peeled and diced
            1 onion, diced
            1 bay leaf
            1 cinnamon stick
            ½ teaspoon ground allspice
            sea salt and ground pepper
            150ml red wine
            350ml tomato passata
            650ml water

            TO FINISH
            2 tablespoons extra virgin olive oil
            250 grams orzo or risoni pasta
            250ml boiling water
            2 teaspoons fine salt
            cracked black pepper
            20 grams dry mizithra or
            kefalograviera, see Cook's note

            Preheat the oven to 180°C fan bake.

            Heat the oil in a large Dutch oven or
            casserole dish. In batches, add the beef
            and sear until brown on all sides. Transfer
            to a plate as it's browned.

            36 DISH | dish.co.nz

            Add the carrot, onion, bay leaf, cinnamon
            and allspice to the pot, season with salt
            and pepper and cook for 5 minutes or
            until soft. Add the wine, passata, water
            and the beef and any resting juices and
            stir to combine. Cover and cook in the
            oven for 1¾–2 hours or until the beef
            is nice and soft. If the beef isn't soft yet,
            continue to cook longer.

            TO FINISH: Heat the oil in a medium
            frying pan and add the orzo. Cook for 3–4
            minutes or until the orzo starts to turn
            golden brown.

            Remove the dish from the oven and discard
            the cinnamon stick. Add the toasted orzo,
            water and salt, and crack over some
            pepper. Stir to combine, cover, then put
            back in the oven for another 25 minutes,
            gently stirring twice while cooking.

            Remove from oven, give it one last stir
            and grate over the cheese. SERVES 4

            COOK'S NOTE: Dry mizithra is a hard,
            aged whey cheese, while kefalograviera
            is a firm, salty sheep/goat milk cheese
            that is a cross between kefalotyri and
            graviera. Pecorino Romano can be used
            if these aren't available.
        """.trimIndent()

        val root = json.parseToJsonElement(
            parser.parseRecipeTextLocally(text, RecipePromptConfig(preset = RecipeSourcePreset.JOURNAL_COOKBOOK))
        ).jsonObject

        assertEquals("Beef Giouvetsi", root["title"]!!.jsonPrimitive.content)
        assertEquals(4f, root["portion"]!!.jsonObject["value"]!!.jsonPrimitive.float, 0.001f)

        val mainIngs = root["ingredients"]!!.jsonArray
        assertEquals(11, mainIngs.size)

        val beef = mainIngs.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("beef chuck", ignoreCase = true) }.jsonObject
        assertEquals("beef chuck steak, cut into 4cm cubes", beef["name"]!!.jsonPrimitive.content)
        assertEquals(800f, beef["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("g", beef["measurement"]!!.jsonPrimitive.content)

        val saltPepper = mainIngs.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("sea salt", ignoreCase = true) }.jsonObject
        assertEquals("to taste", saltPepper["measurement"]!!.jsonPrimitive.content)

        assertTrue(mainIngs.none { it.jsonObject["name"]!!.jsonPrimitive.content.contains("Oikos", ignoreCase = true) })

        val dividers = root["dividers"]!!.jsonArray
        assertEquals(1, dividers.size)
        assertEquals("To Finish", dividers[0].jsonObject["title"]!!.jsonPrimitive.content)
        val finishIngs = dividers[0].jsonObject["ingredients"]!!.jsonArray
        assertEquals(6, finishIngs.size)

        val cheese = finishIngs.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("mizithra", ignoreCase = true) }.jsonObject
        assertEquals("dry mizithra or kefalograviera, see Cook's note", cheese["name"]!!.jsonPrimitive.content)
        assertEquals(20f, cheese["value"]!!.jsonPrimitive.float, 0.001f)
        assertEquals("g", cheese["measurement"]!!.jsonPrimitive.content)

        val blackPepper = finishIngs.first { it.jsonObject["name"]!!.jsonPrimitive.content.contains("cracked black pepper", ignoreCase = true) }.jsonObject
        assertEquals("to taste", blackPepper["measurement"]!!.jsonPrimitive.content)

        val methods = root["methods"]!!.jsonArray
        assertEquals(6, methods.size)
        assertTrue(methods[0].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Preheat the oven"))
        assertTrue(methods[1].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Heat the oil"))
        assertTrue(methods[2].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Add the carrot"))
        assertTrue(methods[3].jsonObject["value"]!!.jsonPrimitive.content.startsWith("TO FINISH: Heat the oil"))
        assertTrue(methods[4].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Remove the dish from the oven"))
        assertTrue(methods[5].jsonObject["value"]!!.jsonPrimitive.content.startsWith("Remove from oven"))
        assertFalse(methods[5].jsonObject["value"]!!.jsonPrimitive.content.contains("SERVES", ignoreCase = true))
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("dish.co.nz", ignoreCase = true) })
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("36 DISH") })
        assertTrue(methods.none { it.jsonObject["value"]!!.jsonPrimitive.content.contains("COOK'S NOTE", ignoreCase = true) })

        val eqNames = root["equipments"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue(eqNames.contains("Dutch oven"))
        assertTrue(eqNames.contains("Baking dish"))
        assertTrue(eqNames.contains("Frying pan"))
    }
}

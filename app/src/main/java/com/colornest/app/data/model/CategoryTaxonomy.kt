package com.colornest.app.data.model

data class SubcategoryNode(
    val name: String,
    val topics: List<String> = emptyList()
)

data class CategoryNode(
    val name: String,
    val subcategories: List<SubcategoryNode>
)

data class NormalizedClassification(
    val category: String,
    val subcategory: String,
    val topic: String
)

object CategoryTaxonomy {

    const val USER_GALLERY_CATEGORY = "User Gallery"
    const val UNCATEGORIZED_CATEGORY = "Uncategorized"

    val categories: List<CategoryNode> = listOf(
        CategoryNode(
            name = "Animals & Wildlife",
            subcategories = listOf(
                SubcategoryNode("Mammals", listOf("Cats", "Dogs", "Foxes", "Wolves", "Bears", "Deer", "Rabbits & Hares", "Squirrels", "Horses", "Elephants", "Lions", "Tigers", "Monkeys & Apes", "Giraffes", "Zebras", "Farm Mammals", "Wild Mammals")),
                SubcategoryNode("Birds", listOf("Songbirds", "Owls", "Eagles & Hawks", "Parrots", "Waterfowl", "Chickens & Roosters", "Peacocks", "Penguins", "Hummingbirds", "Tropical Birds")),
                SubcategoryNode("Reptiles & Amphibians", listOf("Snakes", "Lizards", "Turtles", "Crocodiles & Alligators", "Frogs", "Salamanders", "Chameleons")),
                SubcategoryNode("Aquatic Animals", listOf("Fish", "Sharks", "Whales", "Dolphins", "Seals & Sea Lions", "Octopuses", "Jellyfish", "Seahorses", "Crustaceans", "Coral Reef Life")),
                SubcategoryNode("Insects & Bugs", listOf("Butterflies", "Moths", "Bees", "Ladybugs", "Dragonflies", "Beetles", "Spiders", "Caterpillars", "Ants")),
                SubcategoryNode("Farm & Domestic Animals", listOf("Farmyard Animals", "Pets", "Livestock", "Poultry", "Barnyard Scenes")),
                SubcategoryNode("Prehistoric Animals", listOf("Dinosaurs", "Marine Reptiles", "Prehistoric Mammals", "Fossils")),
                SubcategoryNode("Animal Habitats", listOf("Jungle Animals", "Safari Animals", "Woodland Animals", "Arctic Animals", "Desert Animals", "Rainforest Animals", "Ocean Animals", "Australian Wildlife")),
                SubcategoryNode("Mythical Animals", listOf("Dragons", "Phoenixes", "Unicorns", "Griffins", "Sea Serpents", "Hybrid Creatures"))
            )
        ),
        CategoryNode(
            name = "Botanical & Nature",
            subcategories = listOf(
                SubcategoryNode("Flowers", listOf("Roses", "Sunflowers", "Tulips", "Daisies", "Lilies", "Orchids", "Wildflowers", "Tropical Flowers", "Garden Flowers", "Flower Bouquets")),
                SubcategoryNode("Plants & Foliage", listOf("Houseplants", "Succulents", "Cacti", "Ferns", "Vines", "Tropical Leaves", "Herbs", "Grasses", "Shrubs")),
                SubcategoryNode("Trees", listOf("Deciduous Trees", "Evergreen Trees", "Fruit Trees", "Cherry Blossoms", "Forest Trees", "Ancient Trees")),
                SubcategoryNode("Fruits & Vegetables", listOf("Fruits", "Vegetables", "Berries", "Citrus", "Tropical Fruits", "Garden Produce")),
                SubcategoryNode("Mushrooms & Fungi", listOf("Mushrooms", "Toadstools", "Forest Fungi", "Fantasy Mushrooms")),
                SubcategoryNode("Gardening", listOf("Garden Beds", "Greenhouses", "Potted Plants", "Garden Tools", "Garden Scenes")),
                SubcategoryNode("Natural Elements", listOf("Leaves", "Seeds & Pods", "Branches", "Vines", "Pinecones", "Botanical Specimens"))
            )
        ),
        CategoryNode(
            name = "Mandalas, Patterns & Geometry",
            subcategories = listOf(
                SubcategoryNode("Mandalas", listOf("Floral Mandalas", "Geometric Mandalas", "Animal Mandalas", "Nature Mandalas", "Spiritual Mandalas", "Circular Mandalas", "Intricate Mandalas", "Simple Mandalas")),
                SubcategoryNode("Geometric Patterns", listOf("Tessellations", "Symmetry", "Sacred Geometry", "Repeating Shapes", "Optical Illusions", "3D Geometry")),
                SubcategoryNode("Abstract Patterns", listOf("Organic Patterns", "Flowing Lines", "Abstract Shapes", "Swirls", "Waves", "Repeating Motifs")),
                SubcategoryNode("Zentangle", listOf("Zentangle Doodles", "Structured Zentangle", "Organic Zentangle", "Floral Zentangle", "Animal Zentangle")),
                SubcategoryNode("Decorative Patterns", listOf("Paisley", "Damask", "Moroccan", "Art Deco", "Ornamental", "Celtic Knots", "Mosaic", "Stained Glass"))
            )
        ),
        CategoryNode(
            name = "Fantasy & Mythical Worlds",
            subcategories = listOf(
                SubcategoryNode("Fairies", listOf("Fairy Portraits", "Fairy Gardens", "Fairy Houses", "Fairy Wings", "Fairy Villages", "Fairy Forests")),
                SubcategoryNode("Dragons", listOf("Western Dragons", "Eastern Dragons", "Baby Dragons", "Dragon Riders", "Dragon Lairs")),
                SubcategoryNode("Unicorns & Magical Horses", listOf("Unicorns", "Pegasus", "Alicorns", "Enchanted Horses")),
                SubcategoryNode("Mermaids & Sea Fantasy", listOf("Mermaids", "Mermen", "Underwater Kingdoms", "Sea Witches", "Magical Sea Creatures")),
                SubcategoryNode("Mythical Creatures", listOf("Griffins", "Phoenixes", "Centaurs", "Kitsune", "Cerberus", "Hydras", "Sphinxes", "Basilisks")),
                SubcategoryNode("Fantasy Characters", listOf("Wizards", "Witches", "Sorcerers", "Elves", "Dwarves", "Goblins", "Trolls", "Orcs", "Magical Guardians")),
                SubcategoryNode("Fantasy Environments", listOf("Enchanted Forests", "Magical Gardens", "Fairy Villages", "Floating Islands", "Fantasy Castles", "Magical Libraries", "Wizard Towers")),
                SubcategoryNode("Mythology", listOf("Greek Mythology", "Norse Mythology", "Egyptian Mythology", "Celtic Mythology", "Japanese Mythology", "Roman Mythology", "Folklore & Legends"))
            )
        ),
        CategoryNode(
            name = "Architecture, Buildings & Places",
            subcategories = listOf(
                SubcategoryNode("Houses & Homes", listOf("Cottages", "Farmhouses", "Victorian Homes", "Modern Homes", "Tiny Houses", "Treehouses", "Cabins", "Mansions")),
                SubcategoryNode("Buildings", listOf("Skyscrapers", "Apartments", "Offices", "Schools", "Libraries", "Shops", "Restaurants", "Churches & Temples")),
                SubcategoryNode("Historic Architecture", listOf("Castles", "Palaces", "Cathedrals", "Ruins", "Ancient Buildings", "Historic Monuments")),
                SubcategoryNode("Cities & Towns", listOf("European Villages", "Small Towns", "City Streets", "Downtown Districts", "Urban Skylines", "Market Squares")),
                SubcategoryNode("Interior Spaces", listOf("Bedrooms", "Kitchens", "Bathrooms", "Living Rooms", "Libraries", "Cafes", "Studios", "Shops & Boutiques")),
                SubcategoryNode("Landmarks", listOf("Famous Monuments", "Bridges", "Towers", "Historic Sites", "World Wonders")),
                SubcategoryNode("Transportation Places", listOf("Train Stations", "Airports", "Harbors", "Gas Stations", "Roads & Highways"))
            )
        ),
        CategoryNode(
            name = "Landscapes & Scenery",
            subcategories = listOf(
                SubcategoryNode("Mountains", listOf("Mountain Ranges", "Snowy Peaks", "Mountain Lakes", "Valleys", "Cliffs")),
                SubcategoryNode("Forests", listOf("Woodlands", "Rainforests", "Pine Forests", "Autumn Forests", "Enchanted Forests")),
                SubcategoryNode("Water Landscapes", listOf("Rivers", "Lakes", "Waterfalls", "Oceans", "Beaches", "Waterways")),
                SubcategoryNode("Deserts", listOf("Sand Dunes", "Canyons", "Oases", "Desert Wildlife")),
                SubcategoryNode("Countryside", listOf("Farmland", "Meadows", "Rolling Hills", "Fields", "Rural Roads")),
                SubcategoryNode("Sky & Weather", listOf("Clouds", "Sunsets", "Sunrises", "Storms", "Rainbows", "Starscapes", "Northern Lights")),
                SubcategoryNode("Seasons", listOf("Spring", "Summer", "Autumn", "Winter")),
                SubcategoryNode("Celestial Scenery", listOf("Moon", "Sun", "Stars", "Galaxies", "Nebulas", "Planets"))
            )
        ),
        CategoryNode(
            name = "People, Characters & Portraits",
            subcategories = listOf(
                SubcategoryNode("People", listOf("Children", "Adults", "Families", "Couples", "Friends", "Groups")),
                SubcategoryNode("Portraits", listOf("Realistic Portraits", "Stylized Portraits", "Fantasy Portraits", "Profile Portraits", "Fashion Portraits")),
                SubcategoryNode("Occupations", listOf("Artists", "Teachers", "Doctors", "Chefs", "Farmers", "Scientists", "Musicians", "First Responders")),
                SubcategoryNode("Characters", listOf("Storybook Characters", "Fantasy Characters", "Historical Characters", "Everyday Characters")),
                SubcategoryNode("Fashion & Beauty", listOf("Clothing", "Hairstyles", "Makeup", "Accessories", "Shoes", "Fashion Design")),
                SubcategoryNode("Activities", listOf("Hobbies", "Sports", "Dancing", "Music", "Reading", "Working", "Celebrations"))
            )
        ),
        CategoryNode(
            name = "Food, Drinks & Cooking",
            subcategories = listOf(
                SubcategoryNode("Fruits", listOf("Apples", "Citrus", "Berries", "Tropical Fruits")),
                SubcategoryNode("Vegetables", listOf("Root Vegetables", "Leafy Greens", "Garden Vegetables")),
                SubcategoryNode("Meals", listOf("Breakfast", "Lunch", "Dinner", "Fast Food", "International Cuisine")),
                SubcategoryNode("Baked Goods", listOf("Cakes", "Cupcakes", "Cookies", "Donuts", "Pies", "Pastries", "Bread")),
                SubcategoryNode("Desserts", listOf("Ice Cream", "Candy", "Chocolate", "Pudding", "Frozen Treats")),
                SubcategoryNode("Drinks", listOf("Coffee", "Tea", "Smoothies", "Juice", "Hot Chocolate")),
                SubcategoryNode("Cooking", listOf("Kitchen Scenes", "Cooking Tools", "Recipes", "Baking Scenes", "Food Presentation"))
            )
        ),
        CategoryNode(
            name = "Objects, Hobbies & Everyday Life",
            subcategories = listOf(
                SubcategoryNode("Household Objects", listOf("Furniture", "Appliances", "Decorations", "Home Accessories")),
                SubcategoryNode("Art & Craft", listOf("Painting", "Drawing", "Knitting", "Crochet", "Sewing", "Quilting", "Pottery", "Scrapbooking")),
                SubcategoryNode("Music", listOf("Instruments", "Musical Notes", "Concerts", "Musicians")),
                SubcategoryNode("Books & Reading", listOf("Bookshelves", "Bookstores", "Reading Nooks", "Libraries")),
                SubcategoryNode("Travel", listOf("Suitcases", "Maps", "Travel Scenes", "Camping", "Road Trips")),
                SubcategoryNode("Technology", listOf("Computers", "Phones", "Gadgets", "Robotics")),
                SubcategoryNode("Collections", listOf("Antiques", "Vintage Objects", "Toys", "Collectibles", "Miniatures"))
            )
        ),
        CategoryNode(
            name = "Vehicles & Transportation",
            subcategories = listOf(
                SubcategoryNode("Cars", listOf("Classic Cars", "Sports Cars", "Vintage Cars", "Modern Cars", "Race Cars")),
                SubcategoryNode("Motorcycles", listOf("Cruisers", "Sport Bikes", "Vintage Motorcycles")),
                SubcategoryNode("Aircraft", listOf("Airplanes", "Helicopters", "Hot Air Balloons", "Spacecraft")),
                SubcategoryNode("Watercraft", listOf("Sailboats", "Yachts", "Ships", "Submarines", "Fishing Boats")),
                SubcategoryNode("Railways", listOf("Steam Trains", "Modern Trains", "Locomotives", "Rail Stations")),
                SubcategoryNode("Other Vehicles", listOf("Bicycles", "Trucks", "Buses", "Tractors", "Construction Vehicles", "Emergency Vehicles"))
            )
        ),
        CategoryNode(
            name = "Holidays, Celebrations & Special Occasions",
            subcategories = listOf(
                SubcategoryNode("Christmas", listOf("Santa Claus", "Christmas Trees", "Ornaments", "Reindeer", "Snowmen", "Christmas Villages", "Gifts")),
                SubcategoryNode("Halloween", listOf("Witches", "Pumpkins", "Ghosts", "Haunted Houses", "Monsters", "Bats")),
                SubcategoryNode("Easter", listOf("Easter Eggs", "Bunnies", "Chicks", "Spring Decorations")),
                SubcategoryNode("Valentine's Day", listOf("Hearts", "Romance", "Flowers", "Love Letters")),
                SubcategoryNode("Thanksgiving", listOf("Harvest", "Turkeys", "Autumn Tables", "Family Gatherings")),
                SubcategoryNode("New Year's", listOf("Fireworks", "Clocks", "Celebrations")),
                SubcategoryNode("Birthdays", listOf("Cakes", "Balloons", "Presents", "Party Decorations")),
                SubcategoryNode("Other Celebrations", listOf("Weddings", "Anniversaries", "Graduations", "Baby Showers", "Seasonal Festivals"))
            )
        ),
        CategoryNode(
            name = "Spirituality, Symbols & Cultural Art",
            subcategories = listOf(
                SubcategoryNode("Spiritual Symbols", listOf("Sacred Geometry", "Symbolic Patterns", "Meditation Imagery", "Spiritual Motifs")),
                SubcategoryNode("Religious Artwork", listOf("Religious Architecture", "Religious Symbols", "Inspirational Scenes", "Religious Stories")),
                SubcategoryNode("Cultural Art", listOf("Celtic Art", "Japanese Art", "Chinese Art", "Indian Art", "African Patterns", "Indigenous-Inspired Art", "Folk Art")),
                SubcategoryNode("Symbolic Imagery", listOf("Zodiac Signs", "Astrology", "Alchemy", "Elements", "Runes", "Mythological Symbols"))
            )
        ),
        CategoryNode(
            name = "Abstract, Artistic & Experimental",
            subcategories = listOf(
                SubcategoryNode("Abstract Art", listOf("Abstract Figures", "Abstract Landscapes", "Color Fields", "Fluid Shapes")),
                SubcategoryNode("Surrealism", listOf("Dream Worlds", "Impossible Objects", "Surreal Landscapes", "Fantasy Architecture")),
                SubcategoryNode("Optical Art", listOf("Op Art", "Illusions", "3D Effects", "Visual Distortions")),
                SubcategoryNode("Line Art", listOf("Minimalist Line Art", "Continuous Line Art", "Detailed Line Art", "Decorative Line Art")),
                SubcategoryNode("Experimental Designs", listOf("Mixed Media Inspired", "Collage Style", "Unusual Patterns", "Experimental Shapes"))
            )
        ),
        CategoryNode(
            name = "Words, Letters & Typography",
            subcategories = listOf(
                SubcategoryNode("Inspirational Quotes"),
                SubcategoryNode("Affirmations"),
                SubcategoryNode("Motivational Sayings"),
                SubcategoryNode("Alphabet"),
                SubcategoryNode("Lettering"),
                SubcategoryNode("Calligraphy"),
                SubcategoryNode("Typography"),
                SubcategoryNode("Numbers"),
                SubcategoryNode("Word Searches & Letter Activities"),
                SubcategoryNode("Decorative Text")
            )
        ),
        CategoryNode(
            name = "Children's Coloring & Learning",
            subcategories = listOf(
                SubcategoryNode("Early Learning", listOf("Alphabet", "Numbers", "Shapes", "Colors", "Basic Objects")),
                SubcategoryNode("Educational", listOf("Science", "Nature", "Geography", "History", "Space")),
                SubcategoryNode("Storybook Themes", listOf("Fairy Tales", "Nursery Rhymes", "Fables", "Bedtime Stories")),
                SubcategoryNode("Simple Coloring", listOf("Large Shapes", "Simple Animals", "Simple Objects", "Beginner Patterns")),
                SubcategoryNode("Activity Pages", listOf("Mazes", "Matching", "Counting", "Spot the Difference"))
            )
        ),
        CategoryNode(
            name = "Science, Space & Technology",
            subcategories = listOf(
                SubcategoryNode("Space", listOf("Planets", "Solar System", "Astronauts", "Rockets", "Galaxies", "Space Stations")),
                SubcategoryNode("Science", listOf("Chemistry", "Biology", "Physics", "Microscopes", "Laboratory Scenes")),
                SubcategoryNode("Human Anatomy", listOf("Skeletons", "Organs", "Muscles", "Anatomical Illustrations")),
                SubcategoryNode("Technology", listOf("Robotics", "Artificial Intelligence", "Futuristic Technology", "Machines")),
                SubcategoryNode("Underwater Science", listOf("Marine Biology", "Ocean Exploration", "Underwater Research"))
            )
        ),
        CategoryNode(
            name = "Sports, Games & Recreation",
            subcategories = listOf(
                SubcategoryNode("Team Sports", listOf("Football", "Soccer", "Basketball", "Baseball", "Hockey", "Volleyball")),
                SubcategoryNode("Individual Sports", listOf("Tennis", "Golf", "Swimming", "Running", "Gymnastics", "Martial Arts")),
                SubcategoryNode("Outdoor Recreation", listOf("Hiking", "Fishing", "Camping", "Gardening", "Cycling")),
                SubcategoryNode("Games", listOf("Board Games", "Chess", "Puzzles", "Video Games", "Playing Cards"))
            )
        ),
        CategoryNode(
            name = "Gothic, Dark & Macabre",
            subcategories = listOf(
                SubcategoryNode("Gothic Architecture", listOf("Gothic Cathedrals", "Gothic Castles", "Victorian Gothic", "Gothic Interiors")),
                SubcategoryNode("Dark Fantasy", listOf("Dark Fairies", "Dark Dragons", "Enchanted Ruins", "Shadow Creatures")),
                SubcategoryNode("Macabre", listOf("Skulls", "Skeletons", "Ghosts", "Haunted Scenes")),
                SubcategoryNode("Gothic Nature", listOf("Dark Forests", "Dead Trees", "Thorny Roses"))
            )
        ),
        CategoryNode(
            name = "Metaphysical & Magic",
            subcategories = listOf(
                SubcategoryNode("Occult & Mystical", listOf("Tarot", "Moon Symbols", "Magical Symbols", "Alchemical Designs")),
                SubcategoryNode("Mystical Nature", listOf("Night Gardens"))
            )
        ),
        CategoryNode(
            name = "Seasonal & Weather Themes",
            subcategories = listOf(
                SubcategoryNode("Spring", listOf("Blossoms", "Baby Animals", "Rain Showers", "Spring Gardens")),
                SubcategoryNode("Summer", listOf("Beaches", "Tropical Scenes", "Summer Activities")),
                SubcategoryNode("Autumn", listOf("Fall Leaves", "Pumpkins", "Harvest", "Woodland Scenes")),
                SubcategoryNode("Winter", listOf("Snowflakes", "Snowy Landscapes", "Winter Animals", "Cozy Interiors")),
                SubcategoryNode("Weather", listOf("Rain", "Snow", "Storms", "Wind", "Sunshine", "Clouds"))
            )
        ),
        CategoryNode(
            name = "Tattoos & Body Art",
            subcategories = listOf(
                SubcategoryNode("Traditional Tattoo Styles", listOf("American Traditional", "Japanese Traditional", "Neo-Traditional", "Tribal", "Polynesian-Inspired")),
                SubcategoryNode("Illustrative Styles", listOf("Fine Line", "Blackwork", "Linework", "Etching & Engraving", "Woodcut", "Sketch Style")),
                SubcategoryNode("Nature & Wildlife Tattoos", listOf("Floral Tattoos", "Animal Tattoos", "Botanical Tattoos", "Insects & Butterflies", "Bird Tattoos", "Ocean Life Tattoos")),
                SubcategoryNode("Symbolic & Decorative Tattoos", listOf("Geometric Tattoos", "Mandala Tattoos", "Sacred Geometry", "Celestial Symbols", "Zodiac Tattoos", "Celtic Knots", "Ornamental Tattoos")),
                SubcategoryNode("Fantasy & Mythology Tattoos", listOf("Dragons", "Mythical Creatures", "Fairies", "Mythological Figures", "Fantasy Symbols")),
                SubcategoryNode("Gothic & Dark Tattoos", listOf("Skulls", "Gothic Motifs", "Dark Florals", "Ravens & Bats", "Occult-Inspired Designs")),
                SubcategoryNode("Lettering & Memorial Tattoos", listOf("Names", "Dates", "Quotes", "Script Lettering", "Memorial Designs")),
                SubcategoryNode("Tattoo Flash & Placement Sheets", listOf("Traditional Flash Sheets", "Mini Tattoo Designs", "Matching Sets", "Sleeve Concepts", "Full-Page Flash"))
            )
        ),
        CategoryNode(
            name = UNCATEGORIZED_CATEGORY,
            subcategories = emptyList()
        ),
        CategoryNode(
            name = "Uncategorized & Miscellaneous",
            subcategories = listOf(
                SubcategoryNode("Unsorted Artwork", listOf("Needs Sorting", "Imported Without Details", "Mixed Subject Matter")),
                SubcategoryNode("Mixed Subjects", listOf("Multiple Main Subjects", "Themed Collages", "Scene Collections", "Assorted Objects")),
                SubcategoryNode("Miscellaneous Designs", listOf("Decorative Elements", "Borders & Frames", "Filler Designs", "Standalone Motifs", "Other Designs")),
                SubcategoryNode("Unknown Subject", listOf("Unclear Image", "Partially Visible Subject", "Unidentified Object")),
                SubcategoryNode("Needs Review", listOf("AI Classification Uncertain", "Duplicate Candidate", "Poor Image Quality", "Manual Review Required"))
            )
        )
    )

    fun allCategoryNames(): List<String> = categories.map { it.name }

    fun subcategoriesFor(categoryName: String): List<SubcategoryNode> =
        categories.firstOrNull { it.name.equals(categoryName, ignoreCase = true) }?.subcategories.orEmpty()

    fun topicsFor(categoryName: String, subcategoryName: String): List<String> =
        subcategoriesFor(categoryName)
            .firstOrNull { it.name.equals(subcategoryName, ignoreCase = true) }
            ?.topics
            .orEmpty()

    fun toPromptOutline(): String = buildString {
        categories.filterNot { it.name.equals(UNCATEGORIZED_CATEGORY, ignoreCase = true) }.forEach { category ->
            appendLine(category.name)
            category.subcategories.forEach { sub ->
                if (sub.topics.isEmpty()) {
                    appendLine("  - ${sub.name}")
                } else {
                    appendLine("  - ${sub.name}: ${sub.topics.joinToString(", ")}")
                }
            }
        }
    }

    fun normalizeClassification(
        rawCategory: String,
        rawSubcategory: String,
        rawTopic: String,
        allowBlankSubcategory: Boolean = false,
        allowBlankTopic: Boolean = false
    ): NormalizedClassification {
        val catTrim = rawCategory.trim()
        val subTrim = rawSubcategory.trim()
        val topicTrim = rawTopic.trim()

        val matchedCategory = categories.firstOrNull { it.name.equals(catTrim, ignoreCase = true) }
            ?: categories.firstOrNull { it.name.contains(catTrim, ignoreCase = true) || catTrim.contains(it.name, ignoreCase = true) }
            ?: categories.firstOrNull { cat ->
                subTrim.isNotBlank() && cat.subcategories.any { it.name.equals(subTrim, ignoreCase = true) }
            }
            ?: categories.find { it.name == "Animals & Wildlife" } ?: categories.first()

        if (matchedCategory.name.equals(UNCATEGORIZED_CATEGORY, ignoreCase = true)) {
            return NormalizedClassification(
                category = UNCATEGORIZED_CATEGORY,
                subcategory = "",
                topic = ""
            )
        }

        if (allowBlankSubcategory && subTrim.isBlank()) {
            return NormalizedClassification(
                category = matchedCategory.name,
                subcategory = "",
                topic = ""
            )
        }

        val matchedSub = matchedCategory.subcategories.firstOrNull { it.name.equals(subTrim, ignoreCase = true) }
            ?: matchedCategory.subcategories.firstOrNull {
                subTrim.isNotBlank() && (it.name.contains(subTrim, ignoreCase = true) || subTrim.contains(it.name, ignoreCase = true))
            }
            ?: matchedCategory.subcategories.firstOrNull { sub ->
                topicTrim.isNotBlank() && sub.topics.any { it.equals(topicTrim, ignoreCase = true) }
            }
            ?: matchedCategory.subcategories.first()

        val matchedTopic = if (matchedSub.topics.isEmpty() || (allowBlankTopic && topicTrim.isBlank())) {
            ""
        } else {
            matchedSub.topics.firstOrNull { it.equals(topicTrim, ignoreCase = true) }
                ?: matchedSub.topics.firstOrNull {
                    topicTrim.isNotBlank() && (it.contains(topicTrim, ignoreCase = true) || topicTrim.contains(it, ignoreCase = true))
                }
                ?: if (allowBlankTopic) "" else matchedSub.topics.first()
        }

        return NormalizedClassification(
            category = matchedCategory.name,
            subcategory = matchedSub.name,
            topic = matchedTopic
        )
    }
}

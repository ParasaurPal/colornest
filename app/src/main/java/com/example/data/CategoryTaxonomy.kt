package com.example.data

data class TaxonomySubcategory(
    val name: String,
    val topics: List<String> = emptyList()
)

data class TaxonomyCategory(
    val name: String,
    val subcategories: List<TaxonomySubcategory>
)

private fun sub(name: String, vararg topics: String) =
    TaxonomySubcategory(name, topics.toList())

object CategoryTaxonomy {
    val all: List<TaxonomyCategory> = listOf(
        TaxonomyCategory(
            name = "Animals & Wildlife",
            subcategories = listOf(
                sub("Mammals", "Cats", "Dogs", "Foxes", "Wolves", "Bears", "Deer", "Rabbits & Hares", "Squirrels", "Horses", "Elephants", "Lions", "Tigers", "Monkeys & Apes", "Giraffes", "Zebras", "Farm Mammals", "Wild Mammals"),
                sub("Birds", "Songbirds", "Owls", "Eagles & Hawks", "Parrots", "Waterfowl", "Chickens & Roosters", "Peacocks", "Penguins", "Hummingbirds", "Tropical Birds"),
                sub("Reptiles & Amphibians", "Snakes", "Lizards", "Turtles", "Crocodiles & Alligators", "Frogs", "Salamanders", "Chameleons"),
                sub("Aquatic Animals", "Fish", "Sharks", "Whales", "Dolphins", "Seals & Sea Lions", "Octopuses", "Jellyfish", "Seahorses", "Crustaceans", "Coral Reef Life"),
                sub("Insects & Bugs", "Butterflies", "Moths", "Bees", "Ladybugs", "Dragonflies", "Beetles", "Spiders", "Caterpillars", "Ants"),
                sub("Farm & Domestic Animals", "Farmyard Animals", "Pets", "Livestock", "Poultry", "Barnyard Scenes"),
                sub("Prehistoric Animals", "Dinosaurs", "Marine Reptiles", "Prehistoric Mammals", "Fossils"),
                sub("Animal Habitats", "Jungle Animals", "Safari Animals", "Woodland Animals", "Arctic Animals", "Desert Animals", "Rainforest Animals", "Ocean Animals", "Australian Wildlife"),
                sub("Mythical Animals", "Dragons", "Phoenixes", "Unicorns", "Griffins", "Sea Serpents", "Hybrid Creatures")
            )
        ),
        TaxonomyCategory(
            name = "Botanical & Nature",
            subcategories = listOf(
                sub("Flowers", "Roses", "Sunflowers", "Tulips", "Daisies", "Lilies", "Orchids", "Wildflowers", "Tropical Flowers", "Garden Flowers", "Flower Bouquets"),
                sub("Plants & Foliage", "Houseplants", "Succulents", "Cacti", "Ferns", "Vines", "Tropical Leaves", "Herbs", "Grasses", "Shrubs"),
                sub("Trees", "Deciduous Trees", "Evergreen Trees", "Fruit Trees", "Cherry Blossoms", "Forest Trees", "Ancient Trees"),
                sub("Fruits & Vegetables", "Fruits", "Vegetables", "Berries", "Citrus", "Tropical Fruits", "Garden Produce"),
                sub("Mushrooms & Fungi", "Mushrooms", "Toadstools", "Forest Fungi", "Fantasy Mushrooms"),
                sub("Gardening", "Garden Beds", "Greenhouses", "Potted Plants", "Garden Tools", "Garden Scenes"),
                sub("Natural Elements", "Leaves", "Seeds & Pods", "Branches", "Vines", "Pinecones", "Botanical Specimens")
            )
        ),
        TaxonomyCategory(
            name = "Mandalas, Patterns & Geometry",
            subcategories = listOf(
                sub("Mandalas", "Floral Mandalas", "Geometric Mandalas", "Animal Mandalas", "Nature Mandalas", "Spiritual Mandalas", "Circular Mandalas", "Intricate Mandalas", "Simple Mandalas"),
                sub("Geometric Patterns", "Tessellations", "Symmetry", "Sacred Geometry", "Repeating Shapes", "Optical Illusions", "3D Geometry"),
                sub("Abstract Patterns", "Organic Patterns", "Flowing Lines", "Abstract Shapes", "Swirls", "Waves", "Repeating Motifs"),
                sub("Zentangle", "Zentangle Doodles", "Structured Zentangle", "Organic Zentangle", "Floral Zentangle", "Animal Zentangle"),
                sub("Decorative Patterns", "Paisley", "Damask", "Moroccan", "Art Deco", "Ornamental", "Celtic Knots", "Mosaic", "Stained Glass")
            )
        ),
        TaxonomyCategory(
            name = "Fantasy & Mythical Worlds",
            subcategories = listOf(
                sub("Fairies", "Fairy Portraits", "Fairy Gardens", "Fairy Houses", "Fairy Wings", "Fairy Villages", "Fairy Forests"),
                sub("Dragons", "Western Dragons", "Eastern Dragons", "Baby Dragons", "Dragon Riders", "Dragon Lairs"),
                sub("Unicorns & Magical Horses", "Unicorns", "Pegasus", "Alicorns", "Enchanted Horses"),
                sub("Mermaids & Sea Fantasy", "Mermaids", "Mermen", "Underwater Kingdoms", "Sea Witches", "Magical Sea Creatures"),
                sub("Mythical Creatures", "Griffins", "Phoenixes", "Centaurs", "Kitsune", "Cerberus", "Hydras", "Sphinxes", "Basilisks"),
                sub("Fantasy Characters", "Wizards", "Witches", "Sorcerers", "Elves", "Dwarves", "Goblins", "Trolls", "Orcs", "Magical Guardians"),
                sub("Fantasy Environments", "Enchanted Forests", "Magical Gardens", "Fairy Villages", "Floating Islands", "Fantasy Castles", "Magical Libraries", "Wizard Towers"),
                sub("Mythology", "Greek Mythology", "Norse Mythology", "Egyptian Mythology", "Celtic Mythology", "Japanese Mythology", "Roman Mythology", "Folklore & Legends")
            )
        ),
        TaxonomyCategory(
            name = "Architecture, Buildings & Places",
            subcategories = listOf(
                sub("Houses & Homes", "Cottages", "Farmhouses", "Victorian Homes", "Modern Homes", "Tiny Houses", "Treehouses", "Cabins", "Mansions"),
                sub("Buildings", "Skyscrapers", "Apartments", "Offices", "Schools", "Libraries", "Shops", "Restaurants", "Churches & Temples"),
                sub("Historic Architecture", "Castles", "Palaces", "Cathedrals", "Ruins", "Ancient Buildings", "Historic Monuments"),
                sub("Cities & Towns", "European Villages", "Small Towns", "City Streets", "Downtown Districts", "Urban Skylines", "Market Squares"),
                sub("Interior Spaces", "Bedrooms", "Kitchens", "Bathrooms", "Living Rooms", "Libraries", "Cafes", "Studios", "Shops & Boutiques"),
                sub("Landmarks", "Famous Monuments", "Bridges", "Towers", "Historic Sites", "World Wonders"),
                sub("Transportation Places", "Train Stations", "Airports", "Harbors", "Gas Stations", "Roads & Highways")
            )
        ),
        TaxonomyCategory(
            name = "Landscapes & Scenery",
            subcategories = listOf(
                sub("Mountains", "Mountain Ranges", "Snowy Peaks", "Mountain Lakes", "Valleys", "Cliffs"),
                sub("Forests", "Woodlands", "Rainforests", "Pine Forests", "Autumn Forests", "Enchanted Forests"),
                sub("Water Landscapes", "Rivers", "Lakes", "Waterfalls", "Oceans", "Beaches", "Waterways"),
                sub("Deserts", "Sand Dunes", "Canyons", "Oases", "Desert Wildlife"),
                sub("Countryside", "Farmland", "Meadows", "Rolling Hills", "Fields", "Rural Roads"),
                sub("Sky & Weather", "Clouds", "Sunsets", "Sunrises", "Storms", "Rainbows", "Starscapes", "Northern Lights"),
                sub("Seasons", "Spring", "Summer", "Autumn", "Winter"),
                sub("Celestial Scenery", "Moon", "Sun", "Stars", "Galaxies", "Nebulas", "Planets")
            )
        ),
        TaxonomyCategory(
            name = "People, Characters & Portraits",
            subcategories = listOf(
                sub("People", "Children", "Adults", "Families", "Couples", "Friends", "Groups"),
                sub("Portraits", "Realistic Portraits", "Stylized Portraits", "Fantasy Portraits", "Profile Portraits", "Fashion Portraits"),
                sub("Occupations", "Artists", "Teachers", "Doctors", "Chefs", "Farmers", "Scientists", "Musicians", "First Responders"),
                sub("Characters", "Storybook Characters", "Fantasy Characters", "Historical Characters", "Everyday Characters"),
                sub("Fashion & Beauty", "Clothing", "Hairstyles", "Makeup", "Accessories", "Shoes", "Fashion Design"),
                sub("Activities", "Hobbies", "Sports", "Dancing", "Music", "Reading", "Working", "Celebrations")
            )
        ),
        TaxonomyCategory(
            name = "Food, Drinks & Cooking",
            subcategories = listOf(
                sub("Fruits", "Apples", "Citrus", "Berries", "Tropical Fruits"),
                sub("Vegetables", "Root Vegetables", "Leafy Greens", "Garden Vegetables"),
                sub("Meals", "Breakfast", "Lunch", "Dinner", "Fast Food", "International Cuisine"),
                sub("Baked Goods", "Cakes", "Cupcakes", "Cookies", "Donuts", "Pies", "Pastries", "Bread"),
                sub("Desserts", "Ice Cream", "Candy", "Chocolate", "Pudding", "Frozen Treats"),
                sub("Drinks", "Coffee", "Tea", "Smoothies", "Juice", "Hot Chocolate"),
                sub("Cooking", "Kitchen Scenes", "Cooking Tools", "Recipes", "Baking Scenes", "Food Presentation")
            )
        ),
        TaxonomyCategory(
            name = "Objects, Hobbies & Everyday Life",
            subcategories = listOf(
                sub("Household Objects", "Furniture", "Appliances", "Decorations", "Home Accessories"),
                sub("Art & Craft", "Painting", "Drawing", "Knitting", "Crochet", "Sewing", "Quilting", "Pottery", "Scrapbooking"),
                sub("Music", "Instruments", "Musical Notes", "Concerts", "Musicians"),
                sub("Books & Reading", "Bookshelves", "Bookstores", "Reading Nooks", "Libraries"),
                sub("Travel", "Suitcases", "Maps", "Travel Scenes", "Camping", "Road Trips"),
                sub("Technology", "Computers", "Phones", "Gadgets", "Robotics"),
                sub("Collections", "Antiques", "Vintage Objects", "Toys", "Collectibles", "Miniatures")
            )
        ),
        TaxonomyCategory(
            name = "Vehicles & Transportation",
            subcategories = listOf(
                sub("Cars", "Classic Cars", "Sports Cars", "Vintage Cars", "Modern Cars", "Race Cars"),
                sub("Motorcycles", "Cruisers", "Sport Bikes", "Vintage Motorcycles"),
                sub("Aircraft", "Airplanes", "Helicopters", "Hot Air Balloons", "Spacecraft"),
                sub("Watercraft", "Sailboats", "Yachts", "Ships", "Submarines", "Fishing Boats"),
                sub("Railways", "Steam Trains", "Modern Trains", "Locomotives", "Rail Stations"),
                sub("Other Vehicles", "Bicycles", "Trucks", "Buses", "Tractors", "Construction Vehicles", "Emergency Vehicles")
            )
        ),
        TaxonomyCategory(
            name = "Holidays, Celebrations & Special Occasions",
            subcategories = listOf(
                sub("Christmas", "Santa Claus", "Christmas Trees", "Ornaments", "Reindeer", "Snowmen", "Christmas Villages", "Gifts"),
                sub("Halloween", "Witches", "Pumpkins", "Ghosts", "Haunted Houses", "Monsters", "Bats"),
                sub("Easter", "Easter Eggs", "Bunnies", "Chicks", "Spring Decorations"),
                sub("Valentine's Day", "Hearts", "Romance", "Flowers", "Love Letters"),
                sub("Thanksgiving", "Harvest", "Turkeys", "Autumn Tables", "Family Gatherings"),
                sub("New Year's", "Fireworks", "Clocks", "Celebrations"),
                sub("Birthdays", "Cakes", "Balloons", "Presents", "Party Decorations"),
                sub("Other Celebrations", "Weddings", "Anniversaries", "Graduations", "Baby Showers", "Seasonal Festivals")
            )
        ),
        TaxonomyCategory(
            name = "Spirituality, Symbols & Cultural Art",
            subcategories = listOf(
                sub("Spiritual Symbols", "Sacred Geometry", "Symbolic Patterns", "Meditation Imagery", "Spiritual Motifs"),
                sub("Religious Artwork", "Religious Architecture", "Religious Symbols", "Inspirational Scenes", "Religious Stories"),
                sub("Cultural Art", "Celtic Art", "Japanese Art", "Chinese Art", "Indian Art", "African Patterns", "Indigenous-Inspired Art", "Folk Art"),
                sub("Symbolic Imagery", "Zodiac Signs", "Astrology", "Alchemy", "Elements", "Runes", "Mythological Symbols")
            )
        ),
        TaxonomyCategory(
            name = "Abstract, Artistic & Experimental",
            subcategories = listOf(
                sub("Abstract Art", "Abstract Figures", "Abstract Landscapes", "Color Fields", "Fluid Shapes"),
                sub("Surrealism", "Dream Worlds", "Impossible Objects", "Surreal Landscapes", "Fantasy Architecture"),
                sub("Optical Art", "Op Art", "Illusions", "3D Effects", "Visual Distortions"),
                sub("Line Art", "Minimalist Line Art", "Continuous Line Art", "Detailed Line Art", "Decorative Line Art"),
                sub("Experimental Designs", "Mixed Media Inspired", "Collage Style", "Unusual Patterns", "Experimental Shapes")
            )
        ),
        TaxonomyCategory(
            name = "Words, Letters & Typography",
            subcategories = listOf(
                sub("Inspirational Quotes"),
                sub("Affirmations"),
                sub("Motivational Sayings"),
                sub("Alphabet"),
                sub("Lettering"),
                sub("Calligraphy"),
                sub("Typography"),
                sub("Numbers"),
                sub("Word Searches & Letter Activities"),
                sub("Decorative Text")
            )
        ),
        TaxonomyCategory(
            name = "Children's Coloring & Learning",
            subcategories = listOf(
                sub("Early Learning", "Alphabet", "Numbers", "Shapes", "Colors", "Basic Objects"),
                sub("Educational", "Science", "Nature", "Geography", "History", "Space"),
                sub("Storybook Themes", "Fairy Tales", "Nursery Rhymes", "Fables", "Bedtime Stories"),
                sub("Simple Coloring", "Large Shapes", "Simple Animals", "Simple Objects", "Beginner Patterns"),
                sub("Activity Pages", "Mazes", "Matching", "Counting", "Spot the Difference")
            )
        ),
        TaxonomyCategory(
            name = "Science, Space & Technology",
            subcategories = listOf(
                sub("Space", "Planets", "Solar System", "Astronauts", "Rockets", "Galaxies", "Space Stations"),
                sub("Science", "Chemistry", "Biology", "Physics", "Microscopes", "Laboratory Scenes"),
                sub("Human Anatomy", "Skeletons", "Organs", "Muscles", "Anatomical Illustrations"),
                sub("Technology", "Robotics", "Artificial Intelligence", "Futuristic Technology", "Machines"),
                sub("Underwater Science", "Marine Biology", "Ocean Exploration", "Underwater Research")
            )
        ),
        TaxonomyCategory(
            name = "Sports, Games & Recreation",
            subcategories = listOf(
                sub("Team Sports", "Football", "Soccer", "Basketball", "Baseball", "Hockey", "Volleyball"),
                sub("Individual Sports", "Tennis", "Golf", "Swimming", "Running", "Gymnastics", "Martial Arts"),
                sub("Outdoor Recreation", "Hiking", "Fishing", "Camping", "Gardening", "Cycling"),
                sub("Games", "Board Games", "Chess", "Puzzles", "Video Games", "Playing Cards")
            )
        ),
        TaxonomyCategory(
            name = "Gothic, Dark & Macabre",
            subcategories = listOf(
                sub("Gothic Architecture", "Gothic Cathedrals", "Gothic Castles", "Victorian Gothic", "Gothic Interiors"),
                sub("Dark Fantasy", "Dark Fairies", "Dark Dragons", "Enchanted Ruins", "Shadow Creatures"),
                sub("Macabre", "Skulls", "Skeletons", "Ghosts", "Haunted Scenes"),
                sub("Gothic Nature", "Dark Forests", "Dead Trees", "Thorny Roses")
            )
        ),
        TaxonomyCategory(
            name = "Metaphysical & Magic",
            subcategories = listOf(
                sub("Occult & Mystical", "Tarot", "Moon Symbols", "Magical Symbols", "Alchemical Designs"),
                sub("Mystical Nature", "Night Gardens")
            )
        ),
        TaxonomyCategory(
            name = "Seasonal & Weather Themes",
            subcategories = listOf(
                sub("Spring", "Blossoms", "Baby Animals", "Rain Showers", "Spring Gardens"),
                sub("Summer", "Beaches", "Tropical Scenes", "Summer Activities"),
                sub("Autumn", "Fall Leaves", "Pumpkins", "Harvest", "Woodland Scenes"),
                sub("Winter", "Snowflakes", "Snowy Landscapes", "Winter Animals", "Cozy Interiors"),
                sub("Weather", "Rain", "Snow", "Storms", "Wind", "Sunshine", "Clouds")
            )
        ),
        TaxonomyCategory(
            name = "Tattoos & Body Art",
            subcategories = listOf(
                sub("Traditional Tattoo Styles", "American Traditional", "Japanese Traditional", "Neo-Traditional", "Tribal", "Polynesian-Inspired"),
                sub("Illustrative Styles", "Fine Line", "Blackwork", "Linework", "Etching & Engraving", "Woodcut", "Sketch Style"),
                sub("Nature & Wildlife Tattoos", "Floral Tattoos", "Animal Tattoos", "Botanical Tattoos", "Insects & Butterflies", "Bird Tattoos", "Ocean Life Tattoos"),
                sub("Symbolic & Decorative Tattoos", "Geometric Tattoos", "Mandala Tattoos", "Sacred Geometry", "Celestial Symbols", "Zodiac Tattoos", "Celtic Knots", "Ornamental Tattoos"),
                sub("Fantasy & Mythology Tattoos", "Dragons", "Mythical Creatures", "Fairies", "Mythological Figures", "Fantasy Symbols"),
                sub("Gothic & Dark Tattoos", "Skulls", "Gothic Motifs", "Dark Florals", "Ravens & Bats", "Occult-Inspired Designs"),
                sub("Lettering & Memorial Tattoos", "Names", "Dates", "Quotes", "Script Lettering", "Memorial Designs"),
                sub("Tattoo Flash & Placement Sheets", "Traditional Flash Sheets", "Mini Tattoo Designs", "Matching Sets", "Sleeve Concepts", "Full-Page Flash")
            )
        ),
        TaxonomyCategory(
            name = "Uncategorized & Miscellaneous",
            subcategories = listOf(
                sub("Unsorted Artwork", "Needs Sorting", "Imported Without Details", "Mixed Subject Matter"),
                sub("Mixed Subjects", "Multiple Main Subjects", "Themed Collages", "Scene Collections", "Assorted Objects"),
                sub("Miscellaneous Designs", "Decorative Elements", "Borders & Frames", "Filler Designs", "Standalone Motifs", "Other Designs"),
                sub("Unknown Subject", "Unclear Image", "Partially Visible Subject", "Unidentified Object"),
                sub("Needs Review", "AI Classification Uncertain", "Duplicate Candidate", "Poor Image Quality", "Manual Review Required")
            )
        ),
        TaxonomyCategory(
            name = "User Gallery",
            subcategories = listOf(
                sub("Colored Copies", "Colored Artwork", "Finished Pages", "Edited Copies"),
                sub("Personal Artwork", "Custom Artwork", "Imported Finished Art")
            )
        )
    )

    val aiTaggableCategories: List<TaxonomyCategory>
        get() = all.filter { it.name != "User Gallery" }

    val categoryNames: List<String>
        get() = all.map { it.name }

    fun subcategoriesFor(category: String): List<String> =
        all.find { it.name == category }?.subcategories?.map { it.name }.orEmpty()

    fun topicsFor(category: String, subcategory: String): List<String> =
        all.find { it.name == category }
            ?.subcategories
            ?.find { it.name == subcategory }
            ?.topics
            .orEmpty()

    fun buildPromptHierarchy(): String = aiTaggableCategories.joinToString("\n") { category ->
        val subs = category.subcategories.joinToString("; ") { sub ->
            if (sub.topics.isEmpty()) sub.name
            else "${sub.name} [${sub.topics.joinToString(", ")}]"
        }
        "${category.name}: $subs"
    }
}

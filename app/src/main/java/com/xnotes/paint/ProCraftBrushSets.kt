package com.xnotes.paint

/**
 * ProCraft brush library organization: 37 stock sets plus its Legacy set, with the same
 * brush names (The ProCraft project is MIT OR Apache-2.0; only the names/set layout are
 * mirrored here, every preset is built by [PaintBrushes] for this app's paint engine).
 */
internal object ProCraftBrushSets {
    val SETS: List<Pair<String, List<String>>> = listOf(
        "Pencils" to listOf(
            "Pangolin", "Ibis", "Lundy", "Protea", "Sooty", "Highmoor",
            "Orbweaver", "Olympus", "Aberdeen", "Shaggybark"
        ),
        "Pens" to listOf(
            "Beluga", "Merlin", "Tundra", "Copperwing", "Dunlin", "Belvedere",
            "Shannon", "Ellesmere", "Acetate", "Invergarry"
        ),
        "Inks" to listOf(
            "Petrel", "Elsewhere", "Sparrowhawk", "Swallow", "Nighthawk", "Limehouse",
            "Mossbank", "Pastoral", "Warbler", "Goldcrest"
        ),
        "Markers" to listOf(
            "Jackdaw", "Daydreamer", "Ainslie", "Quinn", "Legionary", "Cypress",
            "Arcadia", "Leopard", "Yarra", "Easterly"
        ),
        "Pastels" to listOf(
            "Fairlie", "Rookwood", "Trevose", "Mirrin", "Firecrest", "Brookbank",
            "Bilby", "Bluestar", "Backcountry", "Wallaby"
        ),
        "Oils" to listOf(
            "Narwhal", "Charming", "Fig", "Cockle", "Lestrade", "Evergreen",
            "Nori", "Sea Cadet", "Plover", "Wombat"
        ),
        "Paints" to listOf(
            "Verbena", "Belmont", "Goodwill", "Leura", "Pin Oak", "Nautilus",
            "Rosedale", "Wexcombe", "Hector", "Pheasant"
        ),
        "Gouache" to listOf(
            "Pansy", "Bittern", "Daphne", "Nimbus", "Lorelei", "Kingsley",
            "Caramel", "Padstow", "Humpback", "Elfin Saddle"
        ),
        "Watercolors" to listOf(
            "Grey Heron", "Yarrow", "Puffin", "Glenbrook", "Torrent", "Shorewalker",
            "Hermit Falls", "Bridgeport", "Arctic Golden", "Whitsand Bay"
        ),
        "Charcoal" to listOf(
            "Venetian", "Marlborough", "Correa", "Redstart", "Hazelgrove", "Aqueduct",
            "Andromeda", "Arame", "Underhill", "Etna"
        ),
        "Basics" to listOf(
            "Ringwood", "Ranger", "Longstone", "Mintleaf", "Woodsman", "Little Crow",
            "Hyacinth", "Austen", "Livingstone", "Finch"
        ),
        "Lettering" to listOf(
            "Bedford", "Serendipity", "Bluebird", "Pierrot", "Griffin", "Cockatiel",
            "Bright Eyed", "Cowslip", "Wavecrest", "Garnet Rose"
        ),
        "Comics" to listOf(
            "Cobalt", "Cottonbud", "Hamilton", "Augustine", "Quetzal", "Wyvern Heath",
            "Crooked Lane", "Quartzite", "White Lilac", "Goldeneye"
        ),
        "Design" to listOf(
            "Gyrfalcon", "Tavira", "Shoestring", "Notable", "Brushtail", "Bounty",
            "Oxbow", "Bloodstone", "Farmstead", "Snow Aster"
        ),
        "Grunge" to listOf(
            "Far South", "Dalmore", "Exemplar", "Snowberry", "Sea Mallow", "Flames",
            "Fairbanks", "Mountain Laurel", "Watercress", "Speedway"
        ),
        "Street Art" to listOf(
            "Kaze", "Hobbs", "Holdencroft", "Victoria Street", "Mayfield", "Mansfield",
            "Hart", "Foxe", "De Soto", "Quorn"
        ),
        "Digital" to listOf(
            "Casuarina", "Tamarina", "Amber Cove", "Gannet", "Mimosa", "Lexi",
            "Kinship", "Crossley", "Huntly", "Abergele"
        ),
        "Creative" to listOf(
            "Fennel Top", "Showy Orchid", "Boscastle", "Lake Mirror", "Turnstone", "Bee-eater",
            "Pomona", "Tanglewood", "Burnished Gold", "Rain Delay"
        ),
        "Sketching" to listOf(
            "Spearmint", "6B Pencil", "Artist Crayon", "Eskdale", "HB Pencil", "Anwen Pencil",
            "Oil Pastel", "ProCraft Pencil", "Soft Pastel", "Technical Pencil"
        ),
        "Inking" to listOf(
            "Quicksilver", "Dry Ink", "Caslon", "Inklet", "Fine Tip", "Gel Pen",
            "Banksia", "Matchbox", "Brandt Ink", "Ink Bleed", "Treacle", "Ink Roll",
            "Quagga", "Marker Roll", "Studio Pen", "Technical Pen", "Marker"
        ),
        "Drawing" to listOf(
            "Dusklight", "Coromandel", "Blackwater", "Emerge", "Kitehill", "Little Cedar",
            "Titania", "Lethe", "Merriwa", "Cottonmouth"
        ),
        "Painting" to listOf(
            "Dry Brush", "Acrylic", "Flat Brush", "Valencia", "Jagged Brush", "Rasmus Roll",
            "Oil Paint", "Chroma", "Old Brush", "Severn", "Round Brush", "Stucco",
            "Turpentine", "Gouache", "Fresco", "Wet Acrylic", "Watercolor"
        ),
        "Artistic" to listOf(
            "Polar Lights", "Ironwood", "Grampian", "Allambee", "Old Harbour", "Gumboot",
            "Lunetta", "Cinnamon", "Numbat", "Stray Light"
        ),
        "Calligraphy" to listOf(
            "Highpoint", "Lyceum", "Brush Pen", "Monoline", "Chalk", "Blotchy",
            "Streaks", "Shale Brush", "Script", "Water Pen"
        ),
        "Airbrushing" to listOf(
            "Hard Airbrush", "Hard Blend", "Hard Brush", "Medium Airbrush", "Medium Blend", "Medium Brush",
            "Medium Hard Airbrush", "Medium Hard Blend", "Medium Hard Brush", "Soft Airbrush", "Soft Blend", "Soft Brush"
        ),
        "Textures" to listOf(
            "Mosaic", "Daintree", "Butcherbird", "Fledgling", "Bottlebrush", "Crane Lake",
            "Oblongo", "Grit Roll", "Grid", "Decimals", "Diagonal", "Victorian",
            "Wood", "Cubes", "Rosette", "Grunge"
        ),
        "Abstract" to listOf(
            "Matchman", "Waveform", "Membrane", "Trigonum", "Hexagrid", "Marble",
            "Squall Bay", "Op Art", "Spicule", "Polygons"
        ),
        "Charcoals" to listOf(
            "2B Compressed", "4B Compressed", "6B Compressed", "Burnt Tree", "Carbon Stick", "Charcoal Block",
            "Charcoal Roll", "Vine Charcoal", "Willow Charcoal"
        ),
        "Elements" to listOf(
            "Smoke", "Flames", "Water", "Driven Snow", "Oceans", "Hard Rain",
            "Crystals", "Clouds"
        ),
        "Spraypaints" to listOf(
            "Fat Nozzle", "Fine Nozzle", "Splatter", "Medium Nozzle", "Flicks", "Burst",
            "Drip", "Ultrafine Nozzle"
        ),
        "Materials" to listOf(
            "Lyonesse", "Friarbird", "Fernhill", "Ripsaw", "Ebonwood", "Fine Hair",
            "Flowing Hair", "Russet", "Bougainville", "Tanner", "Noise Brush", "Kerguelen",
            "Stubble", "Old Skin", "Rough Skin", "Short Hair", "Zombie Skin"
        ),
        "Vintage" to listOf(
            "Laurel", "Sunbird", "Grayling", "Toscana", "Groovy", "Flower Power",
            "Bolt", "Fever", "Newsprint", "Zzzap", "Disco", "Rad",
            "Fork Tail"
        ),
        "Luminance" to listOf(
            "Flare", "Bokeh Lights", "Lightpen", "Lightbrush", "Pulse", "Lightleak",
            "Glimmer", "Nebula"
        ),
        "Industrial" to listOf(
            "Caged", "Concrete Block", "Wasteland", "Corrugated Iron", "Heavy Metal", "Rusted Decay",
            "Stone Wall", "Twisted Tree"
        ),
        "Organic" to listOf(
            "Steeples", "Cloudforest", "Silver Birch", "Bladegrass", "Meadowgrass", "Strawflower",
            "Twig", "Reed", "Bamboo", "Frost Birch", "Sable", "Hemp",
            "Clay", "Cotton", "Hessian"
        ),
        "Water" to listOf(
            "Mad Splashes", "Wash", "Water Bleed", "Water Drip", "Water Flicks", "Blotch",
            "Wet Glaze", "Wet Sponge"
        ),
        "Earth" to listOf(
            "Wheatgrass", "Limestone", "Smoky Quartz", "Palm Husk", "Flourish", "Sandstone",
            "River Silt", "Volcanic Ash"
        ),
        "Legacy" to listOf(
            "Graphite", "Soft Pencil", "Technical Pencil", "Lead Holder", "Coloured Pencil", "Sketch Pen",
            "HB Pencil", "6B Pencil", "Graphite Stick", "Charcoal Pencil", "Shading Pencil", "Ballpoint",
            "Round Pen", "Fine Liner", "Brush Pen", "Dip Pen", "Marker", "Dry Ink",
            "Studio Ink", "Gel Pen", "Thick Liner", "Felt Tip", "Rough Ink", "Ink Bleed",
            "Chalk", "Soft Pastel", "Oil Pastel", "Wax Crayon", "Conté", "Hard Pastel",
            "Chalk Pencil", "Pastel Pencil", "Litho Crayon", "Round Brush", "Flat Brush", "Bristle Brush",
            "Dry Brush", "Gouache", "Oil Paint", "Palette Knife", "Filbert", "Fan Brush",
            "Rigger", "Sable", "Impasto", "Acrylic", "Tempera", "Scumble",
            "Wet Wash", "Round Wash", "Granulating Wash", "Blot", "Bleeding Wash", "Flat Wash",
            "Dry Wash", "Salt", "Splash", "Mop Brush", "Chisel Nib", "Script Brush",
            "Monoline", "Ribbon", "Pointed Nib", "Broad Pen", "Italic Nib", "Felt Brush",
            "Copperplate", "Soft Airbrush", "Hard Airbrush", "Medium Airbrush", "Fine Mist", "Flat Airbrush",
            "Grainy Airbrush", "Stipple Airbrush", "Feather Airbrush", "Tight Airbrush", "Spray Can", "Fat Cap",
            "Flick", "Mist", "Drips", "Hard Spray", "Splatter Can", "Skinny Cap",
            "Charcoal Stick", "Willow Charcoal", "Compressed Charcoal", "Vine Charcoal", "Charcoal Dust", "Charcoal Block",
            "Burnt Stick", "Smudged Charcoal", "Soft Charcoal", "Speckles", "Canvas Texture", "Dot Screen",
            "Crosshatch", "Rough Wall", "Grit", "Stipple", "Wood Grain", "Brickwork",
            "Fish Scales", "Cell Wall", "Marble", "Pinstripe", "Honeycomb", "Leather",
            "Sandpaper", "Checkerboard", "Hearts", "Confetti", "Triangles", "Diamonds",
            "Speed Lines", "Scribbles", "Dot Trail", "Dashes", "Fire", "Smoke Puff",
            "Water Drops", "Ripples", "Lightning", "Ice", "Sea Foam", "Fog",
            "Worn Ink", "Letterpress", "Old Paper", "Sepia Wash", "Scratchy Pen", "Rubber Stamp",
            "Faded Print", "Neon", "Glimmer", "Lens Dust", "Flare", "Halo",
            "Light Leak", "Aurora", "Fairy Dust", "Soft Glow", "Overlay Light", "Rusted",
            "Cement", "Grunge", "Scratched Metal", "Steel Wool", "Rivets", "Grime",
            "Oil Stain", "Hair", "Skin Pores", "Freckles", "Reptile", "Coral",
            "Lichen", "Seeds", "Veins", "Leaves", "Grass", "Clouds",
            "Bark", "Foliage", "Pine", "Twigs", "Moss", "Flowers",
            "Fur", "Pebbles", "Feathers", "Reeds", "Sparkle", "Bokeh",
            "Smoke", "Snow", "Light Trail", "Glow", "Stars", "Bubbles",
            "Embers", "Rain", "Snowflakes", "Soft Blender", "Grainy Blender", "Retouch",
            "Highlight", "Shadow", "Noise", "Fine Detail", "Ben Day", "Screen Tone",
            "Comic Ink", "Retro Stipple", "Pop Dots", "Retro Lines", "Offset Print", "Pixel",
            "Dither", "Hatching Pen", "Pixel Checker", "Pixel Spray", "Pixel Round", "Pixel Line"
        ),
    )
}

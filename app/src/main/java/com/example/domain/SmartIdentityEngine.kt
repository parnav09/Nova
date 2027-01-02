package com.example.domain

import com.example.data.local.VaultWorkView
import org.json.JSONArray
import java.util.Locale
import kotlin.math.abs

/**
 * Pure vector emblem categories rendered crisply by NovaEmblemBadge (no PNGs or emoji drift).
 */
enum class EmblemKind {
    LEAF_SWIRL,       // Naruto / Boruto (Hidden Leaf), Studio Ghibli
    STRAW_HAT,        // One Piece (Straw Hat / Jolly Roger)
    WINGS,            // Attack on Titan (Scout Wings), Haikyuu (Karasuno)
    CURSED_SPIRAL,    // Jujutsu Kaisen
    SUN_FLAME,        // Demon Slayer, Dune
    DRAGON_STAR,      // Dragon Ball
    BLADE_CRESCENT,   // Bleach, Sword Art Online
    BOLT_SHIELD,      // My Hero Academia
    DIAMOND_STAR,     // Hunter x Hunter
    APPLE_INK,        // Death Note
    TRANS_CIRCLE,     // Fullmetal Alchemist, Fate
    STAR_FIVE,        // JoJo, Spy x Family, Oshi No Ko, Star Wars
    SAW_BOLT,         // Chainsaw Man, Sakamoto Days
    SHADOW_CROWN,     // Solo Leveling
    LOTUS_STAR,       // Frieren
    MASK_EYE,         // Tokyo Ghoul
    CLOVER,           // Black Clover
    HEX_BALL,         // Blue Lock, Arcane
    AXE_WAVE,         // Vinland Saga
    BRAND_MARK,       // Berserk, Stranger Things
    DELTA_SHIELD,     // Evangelion, Kaiju No. 8, Marvel
    GEASS_EYE,        // Code Geass
    HOURGLASS,        // Steins;Gate, Re:Zero
    LIGHTNING,        // Mob Psycho, Dandadan, Cyberpunk
    FIST_BURST,       // One Punch Man
    CRESCENT_STAR,    // Cowboy Bebop
    WAVE_CREST,       // Gintama, Avatar
    ATOM_RING,        // Dr. Stone, Breaking Bad
    CROWN_CREST,      // Kaguya-sama, Lord of the Rings
    MUSIC_NOTE,       // Bocchi the Rock!
    MONOGRAM          // Crisp stylized fallback for lesser-known / custom titles
}

data class EmblemRule(
    val canonicalKey: String,
    val franchiseName: String,
    val tagLabel: String,
    val emblem: EmblemKind,
    val accentHex: String,
    val aliases: List<String>
)

data class SmartIdentity(
    val franchiseKey: String,
    val franchiseName: String,
    val primaryTagName: String,
    val emblem: EmblemKind,
    val accentHex: String,
    val monogram: String,
    val isCuratedFranchise: Boolean,
    val autoTagNames: List<String>
)

data class TagVisualMeta(
    val emblem: EmblemKind,
    val accentHex: String,
    val monogram: String,
    val isFranchiseTag: Boolean
)

data class TimelineGroup(
    val franchiseKey: String,
    val franchiseName: String,
    val emblemTagName: String,
    val emblem: EmblemKind,
    val accentHex: String,
    val monogram: String,
    val items: List<VaultWorkView>,
    val nextAiringAt: Long?,
    val hasDropToday: Boolean,
    val watchingCount: Int,
    val watchlistCount: Int
)

/**
 * Pure, deterministic, offline-first Smart Franchise & Iconic Emblem Tag Engine.
 * Works globally across all titles (anime, manga, movies, series) with curated
 * iconic emblems for major franchises plus clean monogram/studio/genre fallbacks.
 */
object SmartIdentityEngine {

    private val rules: List<EmblemRule> = listOf(
        EmblemRule("naruto", "Naruto", "Hidden Leaf", EmblemKind.LEAF_SWIRL, "#42D68A",
            listOf("naruto", "shippuden", "boruto", "konoha", "uzumaki")),
        EmblemRule("onepiece", "One Piece", "Straw Hat", EmblemKind.STRAW_HAT, "#F5C451",
            listOf("one piece", "onepiece", "mugiwara", "film red")),
        EmblemRule("attackontitan", "Attack on Titan", "Scout Wings", EmblemKind.WINGS, "#7AB8FF",
            listOf("attack on titan", "shingeki no kyojin", "shingeki", "aot")),
        EmblemRule("jujutsukaisen", "Jujutsu Kaisen", "Cursed Energy", EmblemKind.CURSED_SPIRAL, "#9B6BFF",
            listOf("jujutsu kaisen", "jujutsukaisen", "jjk")),
        EmblemRule("demonslayer", "Demon Slayer", "Demon Corps", EmblemKind.SUN_FLAME, "#FF6A3D",
            listOf("demon slayer", "kimetsu no yaiba", "kimetsu", "mugen train", "hashira")),
        EmblemRule("dragonball", "Dragon Ball", "Dragon Star", EmblemKind.DRAGON_STAR, "#FF9F2E",
            listOf("dragon ball", "dragonball", "dbz", "dragon ball super", "daima")),
        EmblemRule("bleach", "Bleach", "Soul Reaper", EmblemKind.BLADE_CRESCENT, "#4DE3FF",
            listOf("bleach", "thousand year blood war", "tybw")),
        EmblemRule("myheroacademia", "My Hero Academia", "Plus Ultra", EmblemKind.BOLT_SHIELD, "#4FE39B",
            listOf("my hero academia", "boku no hero", "hero academia", "mha")),
        EmblemRule("hunterxhunter", "Hunter x Hunter", "Hunter Crest", EmblemKind.DIAMOND_STAR, "#FF5C6C",
            listOf("hunter x hunter", "hunterxhunter", "hxh")),
        EmblemRule("deathnote", "Death Note", "Shinigami", EmblemKind.APPLE_INK, "#E0485A",
            listOf("death note", "deathnote")),
        EmblemRule("fullmetalalchemist", "Fullmetal Alchemist", "Alchemy Circle", EmblemKind.TRANS_CIRCLE, "#E84B5B",
            listOf("fullmetal alchemist", "hagane no renkinjutsushi", "fmab")),
        EmblemRule("jojo", "JoJo's Bizarre Adventure", "Joestar Star", EmblemKind.STAR_FIVE, "#B16CFF",
            listOf("jojo", "bizarre adventure", "stardust crusaders", "golden wind", "stone ocean", "steel ball run")),
        EmblemRule("chainsawman", "Chainsaw Man", "Public Safety", EmblemKind.SAW_BOLT, "#FF7A2F",
            listOf("chainsaw man", "chainsawman", "reze arc")),
        EmblemRule("sololeveling", "Solo Leveling", "Shadow Monarch", EmblemKind.SHADOW_CROWN, "#8B6CFF",
            listOf("solo leveling", "sololeveling", "arise from the shadow", "ore dake level up")),
        EmblemRule("frieren", "Frieren", "Mage Crest", EmblemKind.LOTUS_STAR, "#6CE8D0",
            listOf("frieren", "sousou no frieren", "beyond journey")),
        EmblemRule("spyxfamily", "Spy x Family", "Eden Star", EmblemKind.STAR_FIVE, "#F5C451",
            listOf("spy x family", "spyxfamily", "code white")),
        EmblemRule("tokyoghoul", "Tokyo Ghoul", "Anteiku", EmblemKind.MASK_EYE, "#FF3D5A",
            listOf("tokyo ghoul", "tokyoghoul")),
        EmblemRule("blackclover", "Black Clover", "Five-Leaf Clover", EmblemKind.CLOVER, "#3CD68C",
            listOf("black clover", "blackclover")),
        EmblemRule("bluelock", "Blue Lock", "Egoist", EmblemKind.HEX_BALL, "#3A9EFF",
            listOf("blue lock", "bluelock", "episode nagi")),
        EmblemRule("haikyuu", "Haikyuu!!", "Karasuno", EmblemKind.WINGS, "#FF8A3D",
            listOf("haikyuu", "haikyu", "dumpster battle")),
        EmblemRule("vinlandsaga", "Vinland Saga", "Vinland", EmblemKind.AXE_WAVE, "#5AB8D9",
            listOf("vinland saga", "vinlandsaga")),
        EmblemRule("berserk", "Berserk", "Brand", EmblemKind.BRAND_MARK, "#E63946",
            listOf("berserk", "golden age arc")),
        EmblemRule("evangelion", "Evangelion", "NERV", EmblemKind.DELTA_SHIELD, "#A15CFF",
            listOf("evangelion", "neon genesis", "rebuild of evangelion")),
        EmblemRule("codegeass", "Code Geass", "Geass", EmblemKind.GEASS_EYE, "#FF2E63",
            listOf("code geass", "lelouch")),
        EmblemRule("steinsgate", "Steins;Gate", "Future Gadget", EmblemKind.HOURGLASS, "#FFB04D",
            listOf("steins;gate", "steins gate", "steinsgate")),
        EmblemRule("mobpsycho", "Mob Psycho 100", "Esper 100%", EmblemKind.LIGHTNING, "#4DE3FF",
            listOf("mob psycho", "mobpsycho")),
        EmblemRule("onepunchman", "One Punch Man", "Hero Assoc.", EmblemKind.FIST_BURST, "#F5C451",
            listOf("one punch man", "onepunchman", "one-punch man")),
        EmblemRule("cowboybebop", "Cowboy Bebop", "Bebop", EmblemKind.CRESCENT_STAR, "#F2B84B",
            listOf("cowboy bebop", "cowboybebop")),
        EmblemRule("swordartonline", "Sword Art Online", "Aincrad", EmblemKind.BLADE_CRESCENT, "#4DE3FF",
            listOf("sword art online", "sao", "alicization")),
        EmblemRule("fate", "Fate", "Command Seal", EmblemKind.TRANS_CIRCLE, "#E84A5F",
            listOf("fate/stay", "fate/zero", "fate stay", "fate zero", "fate grand", "heaven's feel")),
        EmblemRule("rezero", "Re:Zero", "Return", EmblemKind.HOURGLASS, "#8C7BFF",
            listOf("re:zero", "re zero", "rezero")),
        EmblemRule("gintama", "Gintama", "Yorozuya", EmblemKind.WAVE_CREST, "#5EC8FF",
            listOf("gintama")),
        EmblemRule("drstone", "Dr. Stone", "Science Kingdom", EmblemKind.ATOM_RING, "#5FE3A1",
            listOf("dr. stone", "dr stone", "drstone")),
        EmblemRule("dandadan", "Dandadan", "Turbo", EmblemKind.LIGHTNING, "#FF4DA6",
            listOf("dandadan", "dan da dan")),
        EmblemRule("kaijuno8", "Kaiju No. 8", "Defense Force", EmblemKind.DELTA_SHIELD, "#4DE3FF",
            listOf("kaiju no. 8", "kaiju no 8", "kaijuno8")),
        EmblemRule("oshinoko", "Oshi no Ko", "Star Eye", EmblemKind.STAR_FIVE, "#FF4DB8",
            listOf("oshi no ko", "oshinoko")),
        EmblemRule("kaguyasama", "Kaguya-sama", "Student Council", EmblemKind.CROWN_CREST, "#F5A6B8",
            listOf("kaguya-sama", "kaguya sama", "love is war")),
        EmblemRule("bocchitherock", "Bocchi the Rock!", "Kessoku", EmblemKind.MUSIC_NOTE, "#FF73A1",
            listOf("bocchi the rock", "kessoku")),
        EmblemRule("sakamotodays", "Sakamoto Days", "Sakamoto", EmblemKind.SAW_BOLT, "#FFB04D",
            listOf("sakamoto days", "sakamotodays")),
        EmblemRule("cyberpunk", "Cyberpunk: Edgerunners", "Edgerunner", EmblemKind.LIGHTNING, "#F7E348",
            listOf("edgerunners", "cyberpunk")),
        EmblemRule("arcane", "Arcane", "Piltover", EmblemKind.HEX_BALL, "#3FD8FF",
            listOf("arcane")),
        EmblemRule("avatar", "Avatar", "Four Elements", EmblemKind.WAVE_CREST, "#5CCBFF",
            listOf("avatar: the last airbender", "legend of korra", "last airbender")),
        EmblemRule("strangerthings", "Stranger Things", "Upside Down", EmblemKind.BRAND_MARK, "#FF3D4E",
            listOf("stranger things")),
        EmblemRule("breakingbad", "Breaking Bad", "Heisenberg", EmblemKind.ATOM_RING, "#35C8FF",
            listOf("breaking bad", "better call saul")),
        EmblemRule("mcu", "Marvel Cinematic Universe", "Marvel Cinematic Universe", EmblemKind.DELTA_SHIELD, "#FF4252",
            listOf(
                "mcu", "avengers", "spider-man", "spiderman", "iron man", "guardians of the galaxy",
                "loki", "deadpool", "x-men", "visionquest", "thunderbolts", "captain america",
                "black widow", "black panther", "doctor strange", "thor", "ant-man", "wanda",
                "hawkeye", "moon knight", "she-hulk", "daredevil", "agatha", "fantastic four",
                "shang-chi", "eternals", "echo", "secret invasion", "incredible hulk",
                "falcon and the winter soldier", "captain marvel", "ms. marvel", "ms marvel",
                "ironheart", "werewolf by night", "wonder man", "marvel"
            )),
        EmblemRule("dc", "DC Universe", "DC Universe", EmblemKind.BOLT_SHIELD, "#4DE3FF",
            listOf("batman", "superman", "wonder woman", "aquaman", "justice league", "peacemaker", "suicide squad", "shazam", "black adam", "green lantern", "supergirl", "creature commandos", "penguin")),
        EmblemRule("johnwick", "John Wick", "John Wick", EmblemKind.BLADE_CRESCENT, "#D99B43",
            listOf("john wick", "continental", "ballerina")),
        EmblemRule("harrypotter", "Wizarding World", "Wizarding World", EmblemKind.LOTUS_STAR, "#F5C451",
            listOf("harry potter", "fantastic beasts", "hogwarts", "wizarding world")),
        EmblemRule("starwars", "Star Wars", "Star Wars", EmblemKind.STAR_FIVE, "#4DE3FF",
            listOf("star wars", "mandalorian", "andor", "ahsoka", "obi-wan", "boba fett", "clone wars", "bad batch", "acolyte", "skeleton crew")),
        EmblemRule("lotr", "Middle-earth", "Middle-earth", EmblemKind.CROWN_CREST, "#F5C451",
            listOf("lord of the rings", "the hobbit", "rings of power")),
        EmblemRule("ghibli", "Studio Ghibli", "Studio Ghibli", EmblemKind.LEAF_SWIRL, "#6CE0A0",
            listOf("spirited away", "princess mononoke", "totoro", "howl's moving castle", "kiki's delivery", "boy and the heron")),
        EmblemRule("dune", "Dune", "Dune", EmblemKind.SUN_FLAME, "#E89B4D",
            listOf("dune")),
        EmblemRule("tensura", "Tensura", "Tempest", EmblemKind.WAVE_CREST, "#4DE3FF",
            listOf(
                "tensura",
                "that time i got reincarnated as a slime",
                "reincarnated as a slime",
                "tensei shitara slime",
                "slime diaries",
                "tensura nikki",
                "scarlet bond",
                "visions of coleus",
                "coleus no yume",
                "guren no kizuna"
            )),
        EmblemRule("mushokutensei", "Mushoku Tensei", "Jobless Reincarnation", EmblemKind.HOURGLASS, "#F5B841",
            listOf("mushoku tensei", "jobless reincarnation")),
        EmblemRule("overlord", "Overlord", "Nazarick", EmblemKind.SHADOW_CROWN, "#B16CFF",
            listOf("overlord", "sacred kingdom", "ple ple pleiades")),
        EmblemRule("konosuba", "KonoSuba", "Crimson Demon", EmblemKind.LIGHTNING, "#FF6B8B",
            listOf("konosuba", "kono subarashii", "god's blessing on this wonderful world")),
        EmblemRule("apothecarydiaries", "The Apothecary Diaries", "Apothecary", EmblemKind.LOTUS_STAR, "#6CE0A0",
            listOf("apothecary diaries", "kusuriya no hitorigoto")),
        EmblemRule("classroomoftheelite", "Classroom of the Elite", "ANHS", EmblemKind.BRAND_MARK, "#E0485A",
            listOf("classroom of the elite", "youkoso jitsuryoku")),
        EmblemRule("monogatari", "Monogatari", "Araragi", EmblemKind.CRESCENT_STAR, "#C97BFF",
            listOf("bakemonogatari", "nisemonogatari", "kizumonogatari", "monogatari series", "owarimonogatari"))
    )

    private val ruleByTagLower: Map<String, EmblemRule> by lazy {
        val map = LinkedHashMap<String, EmblemRule>()
        rules.forEach { rule ->
            map.putIfAbsent(rule.tagLabel.lowercase(Locale.ROOT), rule)
            map.putIfAbsent(rule.franchiseName.lowercase(Locale.ROOT), rule)
        }
        map
    }

    private val ruleByFranchiseLower: Map<String, EmblemRule> by lazy {
        val map = LinkedHashMap<String, EmblemRule>()
        rules.forEach { rule ->
            map.putIfAbsent(rule.canonicalKey.lowercase(Locale.ROOT), rule)
            map.putIfAbsent(FuzzySearchEngine.compactKey(rule.franchiseName), rule)
        }
        // Keep legacy "marvel" key mapped to unified "mcu" identity
        map["mcu"]?.let { map.putIfAbsent("marvel", it) }
        map
    }

    private val notableStudios = setOf(
        "mappa", "ufotable", "wit studio", "madhouse", "bones", "a-1 pictures", "cloverworks",
        "kyoto animation", "trigger", "production i.g", "science saru", "studio pierrot",
        "toei animation", "sunrise", "coMix wave", "comix wave films", "studio ghibli",
        "david production", "jcstaff", "j.c.staff", "studio bind", "white fox", "kinema citrus"
    )

    fun resolveForItem(
        item: VaultWorkView,
        blueprintCatalog: StoryBlueprintCatalog? = null
    ): SmartIdentity {
        val alts = parseJsonList(item.altTitlesJson)
        val genres = parseJsonList(item.genresJson)
        return resolve(
            title = item.title,
            altTitles = alts,
            studio = item.studio,
            genres = genres,
            mediaType = item.mediaType,
            blueprintCatalog = blueprintCatalog,
            source = item.source,
            providerId = item.providerId,
            franchiseId = item.franchiseId
        )
    }

    fun resolve(
        title: String,
        altTitles: List<String> = emptyList(),
        studio: String = "",
        genres: List<String> = emptyList(),
        mediaType: String = "anime",
        blueprintCatalog: StoryBlueprintCatalog? = null,
        source: String = "",
        providerId: String = "",
        franchiseId: String? = null
    ): SmartIdentity {
        val candidates = (listOf(title) + altTitles).filter { it.isNotBlank() }
        val normalizedPool = candidates.map { it.lowercase(Locale.ROOT) }
        val compactPool = candidates.map { FuzzySearchEngine.compactKey(it) }
        val studioLower = studio.trim().lowercase(Locale.ROOT)

        val matchedBlueprint = blueprintCatalog?.findForProvider(
            source = source,
            providerId = providerId,
            franchiseKey = franchiseId,
            title = title
        )

        val matchedRule = (matchedBlueprint?.let { bp ->
            ruleByFranchiseLower[bp.key.lowercase(Locale.ROOT)]
                ?: ruleByTagLower[bp.name.lowercase(Locale.ROOT)]
        }) ?: rules.firstOrNull { rule ->
            rule.aliases.any { alias ->
                val aLower = alias.lowercase(Locale.ROOT)
                val aCompact = FuzzySearchEngine.compactKey(alias)
                normalizedPool.any { it.contains(aLower) } ||
                    (aCompact.length >= 4 && compactPool.any { it.contains(aCompact) }) ||
                    (rule.canonicalKey == "ghibli" && studioLower.contains("ghibli"))
            }
        }

        // Canonical, compound-split, format-free genres (e.g. "Sci-Fi & Fantasy" -> ["Sci-Fi", "Fantasy"])
        val canonicalGenres = CanonicalGenreNormalizer.normalizeGenres(genres, maxCount = 4)

        val autoTags = linkedSetOf<String>()
        if (studio.isNotBlank() && isNotableStudio(studio)) {
            autoTags.add(NovaTextUtils.toTitleCaseTag(studio))
        }
        canonicalGenres.forEach { autoTags.add(it) }

        if (matchedBlueprint != null || matchedRule != null) {
            val officialName = matchedBlueprint?.name ?: matchedRule!!.franchiseName
            val canonicalKey = matchedBlueprint?.key ?: matchedRule!!.canonicalKey
            val emblem = matchedRule?.emblem ?: EmblemKind.MONOGRAM
            val accentHex = matchedRule?.accentHex ?: deterministicAccentHex(canonicalKey)
            return SmartIdentity(
                franchiseKey = canonicalKey,
                franchiseName = officialName,
                primaryTagName = officialName,
                emblem = emblem,
                accentHex = accentHex,
                monogram = buildMonogram(officialName),
                isCuratedFranchise = true,
                autoTagNames = autoTags.take(5)
            )
        }

        // Clean fallback for standalone / indie titles: never dump format tags or nicknames!
        val cleanFranchise = cleanFranchiseDisplayName(title)
        val key = FranchiseSeasonEngine.franchiseKey(cleanFranchise).ifBlank { "other" }
        val colorHex = deterministicAccentHex(key)

        return SmartIdentity(
            franchiseKey = key,
            franchiseName = cleanFranchise,
            primaryTagName = autoTags.firstOrNull() ?: cleanFranchise,
            emblem = EmblemKind.MONOGRAM,
            accentHex = colorHex,
            monogram = buildMonogram(cleanFranchise),
            isCuratedFranchise = false,
            autoTagNames = autoTags.take(4)
        )
    }

    fun resolveTagVisual(tagName: String): TagVisualMeta {
        val clean = tagName.trim()
        val lower = clean.lowercase(Locale.ROOT)
        ruleByTagLower[lower]?.let { rule ->
            return TagVisualMeta(
                emblem = rule.emblem,
                accentHex = rule.accentHex,
                monogram = buildMonogram(rule.franchiseName),
                isFranchiseTag = true
            )
        }
        val compact = FuzzySearchEngine.compactKey(clean)
        ruleByFranchiseLower[compact]?.let { rule ->
            return TagVisualMeta(
                emblem = rule.emblem,
                accentHex = rule.accentHex,
                monogram = buildMonogram(rule.franchiseName),
                isFranchiseTag = true
            )
        }
        // Subtle thematic icons for common genre tags
        val genreEmblem = when {
            lower in setOf("action", "martial arts", "mecha") -> EmblemKind.BLADE_CRESCENT
            lower in setOf("fantasy", "supernatural", "magic") -> EmblemKind.LOTUS_STAR
            lower in setOf("sci-fi", "science fiction", "space") -> EmblemKind.ATOM_RING
            lower in setOf("music", "idol") -> EmblemKind.MUSIC_NOTE
            lower in setOf("sports") -> EmblemKind.HEX_BALL
            lower in setOf("horror", "thriller", "mystery", "psychological") -> EmblemKind.MASK_EYE
            lower in setOf("adventure") -> EmblemKind.CRESCENT_STAR
            lower in setOf("comedy", "slice of life") -> EmblemKind.SUN_FLAME
            lower in setOf("romance", "drama") -> EmblemKind.DIAMOND_STAR
            else -> EmblemKind.MONOGRAM
        }
        return TagVisualMeta(
            emblem = genreEmblem,
            accentHex = deterministicAccentHex(clean),
            monogram = buildMonogram(clean),
            isFranchiseTag = false
        )
    }

    fun buildMonogram(name: String): String {
        val words = name.trim()
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it.lowercase(Locale.ROOT) !in setOf("the", "of", "a", "an", "no", "in") }
        return when {
            words.isEmpty() -> name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "N"
            words.size == 1 -> words[0].take(2).uppercase(Locale.ROOT)
            else -> "${words[0].first()}${words[1].first()}".uppercase(Locale.ROOT)
        }
    }

    private fun cleanFranchiseDisplayName(title: String): String {
        val beforeColon = title.substringBefore(":").substringBefore(" – ").substringBefore(" - ")
        val stripped = beforeColon.replace(
            Regex("(?i)\\s+(?:the\\s+)?(?:final\\s+season|season\\s*\\d+|\\d+(?:st|nd|rd|th)\\s+season|part\\s*\\d+|cour\\s*\\d+|s\\d+|\\b(?:ii|iii|iv|v|vi)\\b).*$"),
            ""
        ).trim()
        return if (stripped.length >= 3) stripped else title.trim().ifBlank { "Untitled" }
    }

    private fun isNotableStudio(studio: String): Boolean {
        val s = studio.trim().lowercase(Locale.ROOT)
        return notableStudios.any { s.contains(it) }
    }

    private val palette = listOf(
        "#4DE3FF", "#8B6CFF", "#F5C451", "#5FE3A1", "#FF6A8A", "#FFB04D", "#64B5FF", "#D27AFF"
    )

    private fun deterministicAccentHex(seed: String): String {
        val idx = abs(seed.lowercase(Locale.ROOT).hashCode()) % palette.size
        return palette[idx]
    }

    private fun parseJsonList(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}

/**
 * Groups Watching & Watchlist timeline items cleanly into distinguishable Franchise Hubs
 * so Naruto entries, One Piece entries, etc., never jumble into an endless mixed wall.
 */
object TimelineGroupEngine {
    fun group(
        items: List<VaultWorkView>,
        matrixOrder: String,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): List<TimelineGroup> {
        val eligible = items.filter { it.status == "watching" || it.status == "watchlist" }
        if (eligible.isEmpty()) return emptyList()

        val grouped = eligible.groupBy { item ->
            SmartIdentityEngine.resolveForItem(item).franchiseKey
        }

        val hubs = grouped.map { (key, list) ->
            val identity = SmartIdentityEngine.resolveForItem(list.first())
            val sortedItems = if (matrixOrder == "release") {
                list.sortedWith(
                    compareBy<VaultWorkView> { it.nextAiringAt == null }
                        .thenBy { it.nextAiringAt ?: Long.MAX_VALUE }
                        .thenBy { it.releaseDate.ifBlank { "9999" } }
                        .thenBy { it.season }
                        .thenBy { it.title.lowercase(Locale.ROOT) }
                )
            } else {
                list.sortedWith(compareBy<VaultWorkView> { it.sortOrder }.thenByDescending { it.updatedAt })
            }
            val nextDrop = sortedItems.mapNotNull { it.nextAiringAt }.filter { it >= nowUtcMs - 3_600_000L }.minOrNull()
                ?: sortedItems.mapNotNull { it.nextAiringAt }.minOrNull()
            val today = sortedItems.any { item ->
                item.nextAiringAt?.let { NovaTextUtils.isSameLocalDay(it, nowUtcMs) } == true
            }
            TimelineGroup(
                franchiseKey = key,
                franchiseName = identity.franchiseName,
                emblemTagName = identity.primaryTagName,
                emblem = identity.emblem,
                accentHex = identity.accentHex,
                monogram = identity.monogram,
                items = sortedItems,
                nextAiringAt = nextDrop,
                hasDropToday = today,
                watchingCount = sortedItems.count { it.status == "watching" },
                watchlistCount = sortedItems.count { it.status == "watchlist" }
            )
        }

        return if (matrixOrder == "release") {
            hubs.sortedWith(
                compareByDescending<TimelineGroup> { it.hasDropToday }
                    .thenBy { it.nextAiringAt == null }
                    .thenBy { it.nextAiringAt ?: Long.MAX_VALUE }
                    .thenByDescending { it.watchingCount }
                    .thenByDescending { it.items.size }
                    .thenBy { it.franchiseName.lowercase(Locale.ROOT) }
            )
        } else {
            hubs.sortedWith(
                compareBy<TimelineGroup> { it.items.minOfOrNull { item -> item.sortOrder } ?: Int.MAX_VALUE }
                    .thenByDescending { it.watchingCount }
                    .thenBy { it.franchiseName.lowercase(Locale.ROOT) }
            )
        }
    }
}

/**
 * Configurable TMDB API & image base URLs backed by BuildConfig (.env / AI Studio Secrets).
 * Defaults directly to official TMDB endpoints, or cleanly routes through a Cloudflare Worker
 * proxy when TMDB_BASE_URL / TMDB_IMAGE_BASE_URL are set.
 */
object TmdbEndpoints {
    const val DEFAULT_API_BASE_URL = "https://api.themoviedb.org/3"
    const val DEFAULT_IMAGE_BASE_URL = "https://image.tmdb.org/t/p"

    val apiBaseUrl: String
        get() = sanitizeBaseUrl(
            raw = runCatching { com.example.BuildConfig.TMDB_BASE_URL }.getOrDefault(""),
            fallback = DEFAULT_API_BASE_URL
        )

    val imageBaseUrl: String
        get() = sanitizeBaseUrl(
            raw = runCatching { com.example.BuildConfig.TMDB_IMAGE_BASE_URL }.getOrDefault(""),
            fallback = DEFAULT_IMAGE_BASE_URL
        )

    val isUsingProxy: Boolean
        get() = !apiBaseUrl.startsWith("https://api.themoviedb.org") ||
            !imageBaseUrl.startsWith("https://image.tmdb.org")

    val workerOrigin: String?
        get() = if (!isUsingProxy) null else Regex("^(https?://[^/]+)").find(apiBaseUrl)?.groupValues?.getOrNull(1)

    val aniListProxyUrl: String?
        get() = workerOrigin?.let { "$it/nova/anilist" }

    internal fun sanitizeBaseUrl(raw: String?, fallback: String): String {
        val cleaned = raw.orEmpty()
            .trim()
            .trim('"', '\'')
            .trimEnd('/')
        if (cleaned.isEmpty()) return fallback
        val upper = cleaned.uppercase()
        if (upper.startsWith("MY_") || upper.startsWith("YOUR_") || upper.contains("PLACEHOLDER") || upper == "NULL" || upper == "UNDEFINED") {
            return fallback
        }
        return if (cleaned.startsWith("https://") || cleaned.startsWith("http://")) cleaned else fallback
    }
}

/**
 * Enforces crisp high-resolution artwork variants across both live and cached URLs:
 * - TMDB posters: minimum w780, upgrading to original for hero/detail slots.
 * - TMDB backdrops: minimum w1280, upgrading to original for hero/detail slots.
 * - Automatically routes TMDB /t/p/ URLs through TmdbEndpoints.imageBaseUrl (proxy-safe!).
 * - AniList covers & character portraits: upgrades /medium/ or /small/ to /large/.
 */
object PosterUrlUpgrader {
    private val tmdbSizeRegex = Regex("(https?://[^/]+(?:/[^/]+)*/t/p)/(w\\d+|original)/")
    private val aniListCoverLowRegex = Regex("/cover/(small|medium)/")
    private val aniListCoverLargeRegex = Regex("/cover/(small|medium|large)/")
    private val aniListCharLowRegex = Regex("/character/(small|medium)/")

    fun upgradeForWidth(
        url: String?,
        targetWidthPx: Int,
        isBackdrop: Boolean = false,
        imageBaseUrl: String = TmdbEndpoints.imageBaseUrl,
        preferExtraLarge: Boolean = false,
        isStill: Boolean = false
    ): String? {
        if (url.isNullOrBlank()) return url

        if (url.contains("anilistcdn/")) {
            val withCover = url
                .replace("/cover/extraLarge/", "/cover/large/")
                .replace(aniListCoverLowRegex, "/cover/large/")
            return withCover.replace(aniListCharLowRegex, "/character/large/")
        }

        val match = tmdbSizeRegex.find(url) ?: return url
        val existingBase = match.groupValues.getOrNull(1) ?: return url
        val existing = match.groupValues.getOrNull(2) ?: return url
        val targetBase = TmdbEndpoints.sanitizeBaseUrl(imageBaseUrl, TmdbEndpoints.DEFAULT_IMAGE_BASE_URL)

        if (isStill) {
            // TMDB still_sizes ONLY support w92, w185, w300, original — never rewrite to w500/w780/w1280
            val stillSize = when {
                existing == "original" || targetWidthPx >= 900 -> "original"
                else -> "w300"
            }
            if (existingBase == targetBase && stillSize == existing) return url
            return url.replaceFirst(match.value, "$targetBase/$stillSize/")
        }

        val desired = if (isBackdrop) {
            when {
                targetWidthPx >= 1080 -> "original"
                targetWidthPx >= 640 -> "w1280"
                else -> "w780"
            }
        } else {
            when {
                targetWidthPx >= 960 -> "original"
                targetWidthPx >= 620 -> "w780"
                targetWidthPx >= 400 -> "w500"
                else -> "w342"
            }
        }

        val finalSize = when {
            existing == "original" -> "original"
            desired == "original" -> "original"
            (existing.removePrefix("w").toIntOrNull() ?: 0) >= (desired.removePrefix("w").toIntOrNull() ?: 0) -> existing
            else -> desired
        }

        if (existingBase == targetBase && finalSize == existing) return url
        return url.replaceFirst(match.value, "$targetBase/$finalSize/")
    }

    /**
     * Bi-directional resolution selector honoring the user's [EffectiveImageTier] across TMDB
     * and AniList CDNs: upgrades lower-res tokens on `HIGH_4K` AND downgrades high-res tokens
     * on `SAVER` / `BALANCED_HD` while respecting TMDB's valid `still_sizes` tokens.
     */
    fun resolveForTier(
        url: String?,
        tier: com.example.data.media.EffectiveImageTier,
        slotKind: com.example.data.media.AssetSlotKind = com.example.data.media.AssetSlotKind.POSTER,
        targetWidthPx: Int = 520,
        imageBaseUrl: String = TmdbEndpoints.imageBaseUrl
    ): String? {
        if (url.isNullOrBlank()) return url
        val trimmed = url.trim()
        if (trimmed.contains("anilistcdn/")) {
            // AniList CDN hosts covers under /cover/large/, /cover/medium/, /cover/small/
            // (GraphQL `extraLarge` itself points to /cover/large/bx...). Never invent /cover/extraLarge/ (404).
            val coverTarget = when (tier) {
                com.example.data.media.EffectiveImageTier.HIGH_4K -> "/cover/large/"
                com.example.data.media.EffectiveImageTier.BALANCED_HD -> "/cover/large/"
                com.example.data.media.EffectiveImageTier.SAVER -> "/cover/medium/"
            }
            val charTarget = when (tier) {
                com.example.data.media.EffectiveImageTier.SAVER -> "/character/medium/"
                else -> "/character/large/"
            }
            return trimmed
                .replace(Regex("/cover/(small|medium|large|extraLarge)/"), coverTarget)
                .replace(Regex("/character/(small|medium|large)/"), charTarget)
        }
        val match = tmdbSizeRegex.find(trimmed) ?: return trimmed
        val existingBase = match.groupValues.getOrNull(1) ?: return trimmed
        val existing = match.groupValues.getOrNull(2) ?: return trimmed
        val targetBase = TmdbEndpoints.sanitizeBaseUrl(imageBaseUrl, TmdbEndpoints.DEFAULT_IMAGE_BASE_URL)
        val desired = when (slotKind) {
            com.example.data.media.AssetSlotKind.EP_STILL -> when (tier) {
                // TMDB still_sizes strictly support w92, w185, w300, original
                com.example.data.media.EffectiveImageTier.HIGH_4K -> if (targetWidthPx >= 480) "original" else "w300"
                com.example.data.media.EffectiveImageTier.BALANCED_HD -> "w300"
                com.example.data.media.EffectiveImageTier.SAVER -> "w300"
            }
            com.example.data.media.AssetSlotKind.BACKDROP -> when (tier) {
                com.example.data.media.EffectiveImageTier.HIGH_4K -> "original"
                com.example.data.media.EffectiveImageTier.BALANCED_HD -> "w1280"
                com.example.data.media.EffectiveImageTier.SAVER -> "w780"
            }
            com.example.data.media.AssetSlotKind.POSTER -> when (tier) {
                com.example.data.media.EffectiveImageTier.HIGH_4K ->
                    if (targetWidthPx >= 900) "original" else "w780"
                com.example.data.media.EffectiveImageTier.BALANCED_HD -> "w500"
                com.example.data.media.EffectiveImageTier.SAVER -> "w342"
            }
            com.example.data.media.AssetSlotKind.CAST_PROFILE -> when (tier) {
                com.example.data.media.EffectiveImageTier.SAVER -> "w185"
                else -> "w342"
            }
        }
        if (existingBase == targetBase && desired == existing) return trimmed
        return trimmed.replaceFirst(match.value, "$targetBase/$desired/")
    }

    fun cacheSizeBucket(targetWidthPx: Int): String = when {
        targetWidthPx <= 260 -> "sm"
        targetWidthPx <= 620 -> "md"
        else -> "lg"
    }
}


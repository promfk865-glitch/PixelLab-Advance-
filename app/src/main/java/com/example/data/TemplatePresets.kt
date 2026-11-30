package com.example.data

import com.example.R
import com.example.model.*
import java.util.UUID

data class TextStylePreset(
    val id: String,
    val name: String,
    val fontId: String,
    val colorArgb: Long,
    val useGradient: Boolean = false,
    val gradientStartArgb: Long = 0xFF00E5FF,
    val gradientEndArgb: Long = 0xFFFF4D8D,
    val strokeColorArgb: Long = 0xFF000000,
    val strokeWidth: Float = 6f,
    val shadowEnabled: Boolean = true,
    val shadowColorArgb: Long = 0xCC000000,
    val glowEnabled: Boolean = false,
    val glowColorArgb: Long = 0xFF00E5FF,
    val depth3d: Int = 0,
    val depth3dColorArgb: Long = 0xFF1A1D2E,
    val embossEnabled: Boolean = false,
    val bgEnabled: Boolean = false,
    val bgColorArgb: Long = 0xCCFF4D8D,
    val isAllCaps: Boolean = true
)

data class GradientPreset(
    val id: String,
    val name: String,
    val startArgb: Long,
    val endArgb: Long,
    val angleDeg: Float = 135f
)

object TemplatePresets {

    val colorSwatches: List<Long> = listOf(
        0xFFFFFFFF, 0xFF0B0D14, 0xFF00E5FF, 0xFFFF4D8D,
        0xFFFFB300, 0xFF00E676, 0xFFFF1744, 0xFF7C4DFF,
        0xFF2979FF, 0xFFFF6D00, 0xFFE040FB, 0xFF64FFDA,
        0xFFFFEA00, 0xFF1E2233, 0xFF8D99AE, 0xFFD90429
    )

    val gradientPresets: List<GradientPreset> = listOf(
        GradientPreset("cyber", "Cyber Night", 0xFF0F172A, 0xFF1E1B4B, 135f),
        GradientPreset("neon_cyan", "Cyan Pulse", 0xFF00B4D8, 0xFF7209B7, 135f),
        GradientPreset("sunset", "Viral Sunset", 0xFFFF512F, 0xFFDD2476, 135f),
        GradientPreset("emerald", "Emerald Pro", 0xFF0F2027, 0xFF2C5364, 135f),
        GradientPreset("gold_dark", "Obsidian Gold", 0xFF141414, 0xFF3E2723, 135f),
        GradientPreset("royal", "Royal Indigo", 0xFF1A2980, 0xFF26D0CE, 135f),
        GradientPreset("fire", "Gaming Fire", 0xFF4A0000, 0xFFFF4500, 135f),
        GradientPreset("clean_light", "Studio Light", 0xFFF8FAFC, 0xFFE2E8F0, 135f)
    )

    val textPresets: List<TextStylePreset> = listOf(
        TextStylePreset(
            id = "yt_bold",
            name = "YouTube 3D",
            fontId = "anton",
            colorArgb = 0xFFFFEA00,
            strokeColorArgb = 0xFF000000,
            strokeWidth = 9f,
            shadowEnabled = true,
            shadowColorArgb = 0xEE000000,
            depth3d = 6,
            depth3dColorArgb = 0xFF7A2E00
        ),
        TextStylePreset(
            id = "neon_cyan",
            name = "Neon Glow",
            fontId = "bebas_neue",
            colorArgb = 0xFF00E5FF,
            useGradient = true,
            gradientStartArgb = 0xFF00E5FF,
            gradientEndArgb = 0xFF64FFDA,
            strokeColorArgb = 0xFF061A2B,
            strokeWidth = 6f,
            shadowEnabled = true,
            glowEnabled = true,
            glowColorArgb = 0xFF00E5FF
        ),
        TextStylePreset(
            id = "bangla_news",
            name = "Bangla Bold",
            fontId = "noto_bengali",
            colorArgb = 0xFFFFFFFF,
            strokeColorArgb = 0xFF000000,
            strokeWidth = 8f,
            shadowEnabled = true,
            bgEnabled = true,
            bgColorArgb = 0xFFD90429,
            isAllCaps = false
        ),
        TextStylePreset(
            id = "gaming_fire",
            name = "Esports 3D",
            fontId = "bangers",
            colorArgb = 0xFFFFB300,
            useGradient = true,
            gradientStartArgb = 0xFFFFEA00,
            gradientEndArgb = 0xFFFF3D00,
            strokeColorArgb = 0xFF1A0000,
            strokeWidth = 8f,
            depth3d = 7,
            depth3dColorArgb = 0xFF4A0000,
            embossEnabled = true
        ),
        TextStylePreset(
            id = "editorial",
            name = "Gold Luxury",
            fontId = "playfair",
            colorArgb = 0xFFFFD54F,
            useGradient = true,
            gradientStartArgb = 0xFFFFF8E1,
            gradientEndArgb = 0xFFFFB300,
            strokeWidth = 2f,
            strokeColorArgb = 0xFF3E2723,
            embossEnabled = true,
            isAllCaps = false
        ),
        TextStylePreset(
            id = "script_pop",
            name = "Script Pop",
            fontId = "pacifico",
            colorArgb = 0xFFFF4D8D,
            strokeColorArgb = 0xFFFFFFFF,
            strokeWidth = 6f,
            glowEnabled = true,
            glowColorArgb = 0xFFFF4D8D,
            isAllCaps = false
        )
    )

    val demoCatalog: List<DemoTemplateMeta> = listOf(
        DemoTemplateMeta(
            id = "news_breaking",
            title = "ব্রেকিং নিউজ লাইভ",
            subtitle = "Breaking News Broadcast 16:9",
            category = TemplateCategory.NEWS,
            badgeText = "NEWS • LIVE",
            accentColorArgb = 0xFFFF1744
        ),
        DemoTemplateMeta(
            id = "gaming_clutch",
            title = "ই-স্পোর্টস গেমিং প্রো",
            subtitle = "1v4 Clutch Gaming Thumb",
            category = TemplateCategory.GAMING,
            badgeText = "GAMING • 3D",
            accentColorArgb = 0xFFFF6D00,
            sampleDrawableRes = R.drawable.img_sample_thumb_gaming
        ),
        DemoTemplateMeta(
            id = "sports_final",
            title = "খেলাধুলা হাইলাইটস",
            subtitle = "Cricket / Football Final Match",
            category = TemplateCategory.SPORTS,
            badgeText = "SPORTS • HD",
            accentColorArgb = 0xFF00E676
        ),
        DemoTemplateMeta(
            id = "ent_blockbuster",
            title = "বিনোদন ও মুভি রিভিউ",
            subtitle = "Cinema & Drama Blockbuster",
            category = TemplateCategory.ENTERTAINMENT,
            badgeText = "ENTERTAINMENT",
            accentColorArgb = 0xFFE040FB
        ),
        DemoTemplateMeta(
            id = "tech_review",
            title = "টেক রিভিউ ফ্ল্যাগশিপ",
            subtitle = "Gadget & AI Review Thumb",
            category = TemplateCategory.TECH,
            badgeText = "TECH • 2026",
            accentColorArgb = 0xFF00E5FF,
            sampleDrawableRes = R.drawable.img_sample_thumb_tech
        ),
        DemoTemplateMeta(
            id = "edu_masterclass",
            title = "শিক্ষা ও টিউটোরিয়াল",
            subtitle = "Masterclass Step-by-Step",
            category = TemplateCategory.EDUCATION,
            badgeText = "EDUCATION",
            accentColorArgb = 0xFF2979FF
        ),
        DemoTemplateMeta(
            id = "biz_blueprint",
            title = "বিজনেস ও ইনকাম গাইড",
            subtitle = "Pro Strategy & Finance",
            category = TemplateCategory.BUSINESS,
            badgeText = "BUSINESS",
            accentColorArgb = 0xFFFFB300
        ),
        DemoTemplateMeta(
            id = "podcast_talk",
            title = "পডকাস্ট ও টক-শো",
            subtitle = "Exclusive Interview Episode",
            category = TemplateCategory.PODCAST,
            badgeText = "PODCAST",
            accentColorArgb = 0xFFFF4D8D
        ),
        DemoTemplateMeta(
            id = "food_recipe",
            title = "ফুড ভ্লগ ও রেসিপি",
            subtitle = "Viral Kitchen Secret",
            category = TemplateCategory.FOOD,
            badgeText = "FOOD VLOG",
            accentColorArgb = 0xFFFF6D00
        ),
        DemoTemplateMeta(
            id = "motivation_quote",
            title = "মোটিভেশন ও স্টোরি",
            subtitle = "Daily Mindset & Music Cover",
            category = TemplateCategory.MOTIVATION,
            badgeText = "MOTIVATION",
            accentColorArgb = 0xFF64FFDA
        ),
        DemoTemplateMeta(
            id = "bangla_biz_viral",
            title = "বাংলা বিজনেস ভাইরাল",
            subtitle = "Slanted Red/Yellow Bangla Banner",
            category = TemplateCategory.BUSINESS,
            badgeText = "BANGLA • VIRAL",
            accentColorArgb = 0xFFFFEA00
        ),
        DemoTemplateMeta(
            id = "ctr_giant_text",
            title = "হাই-CTR জায়ান্ট টেক্সট",
            subtitle = "Huge BG Text + Sunburst + Highlight Bars",
            category = TemplateCategory.TECH,
            badgeText = "10X CTR • PRO",
            accentColorArgb = 0xFF00E676
        ),
        DemoTemplateMeta(
            id = "viral_12_style",
            title = "ভাইরাল স্টুডিও স্পটলাইট",
            subtitle = "Moody Spotlight + 5X Views Badge",
            category = TemplateCategory.ENTERTAINMENT,
            badgeText = "VIRAL • 5X",
            accentColorArgb = 0xFFFF6D00
        ),
        DemoTemplateMeta(
            id = "shorts_retro_poster",
            title = "শর্টস ও রিলস পোস্টার",
            subtitle = "9:16 Retro Neon Vertical Poster",
            category = TemplateCategory.MOTIVATION,
            badgeText = "9:16 • SHORTS",
            accentColorArgb = 0xFF64FFDA
        ),
        DemoTemplateMeta(
            id = "vector_logo_flame",
            title = "অ্যাবস্ট্রাক্ট ফ্লেম লোগো",
            subtitle = "Layered Gradient Flame Vector Logo",
            category = TemplateCategory.LOGO,
            badgeText = "LOGO • VECTOR",
            accentColorArgb = 0xFFFFB300
        ),
        DemoTemplateMeta(
            id = "minimal_monogram_logo",
            title = "মিনিমাল মনোগ্রাম লোগো",
            subtitle = "Clean Geometric Brand Mark 1:1",
            category = TemplateCategory.LOGO,
            badgeText = "LOGO • MINIMAL",
            accentColorArgb = 0xFF1E2233
        )
    )

    fun createStarterProject(templateKey: String, sampleBgImagePath: String? = null): CanvasProject {
        val bgOrSample: (Long, Long) -> CanvasBackground = { start, end ->
            if (sampleBgImagePath != null) CanvasBackground.Image(sampleBgImagePath, dimAlpha = 0.25f)
            else CanvasBackground.Gradient(start, end, 135f)
        }

        return when (templateKey) {
            "news_breaking" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "ব্রেকিং নিউজ থাম্বনেইল",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF1A050B, 0xFF0A0D18, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Red News Bar",
                        shapeType = ShapeType.RECT,
                        xNorm = 0.5f,
                        yNorm = 0.86f,
                        widthNorm = 1.65f,
                        heightNorm = 0.22f,
                        fillColorArgb = 0xFFD90429,
                        useGradient = true,
                        gradientEndArgb = 0xFF8D0801
                    ),
                    ShapeLayer(
                        name = "Highlight Card",
                        shapeType = ShapeType.ROUNDED_RECT,
                        xNorm = 0.5f,
                        yNorm = 0.44f,
                        widthNorm = 1.48f,
                        heightNorm = 0.58f,
                        fillColorArgb = 0x22FFFFFF,
                        useGradient = false,
                        strokeColorArgb = 0xAAFF1744,
                        strokeWidth = 4f,
                        cornerRadius = 24f
                    ),
                    StickerLayer(
                        name = "LIVE Tag",
                        stickerType = StickerType.BADGE_LIVE,
                        labelText = "BREAKING",
                        xNorm = 0.20f,
                        yNorm = 0.16f,
                        primaryColorArgb = 0xFFFF1744,
                        accentColorArgb = 0xFFFFFFFF,
                        sizeNorm = 0.24f
                    ),
                    TextLayer(
                        name = "Bangla Headline",
                        text = "এইমাত্র পাওয়া\nবড় খবর!",
                        fontId = "noto_bengali",
                        fontSizeSp = 46f,
                        xNorm = 0.5f,
                        yNorm = 0.46f,
                        colorArgb = 0xFFFFEA00,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 9f,
                        depth3d = 5,
                        depth3dColorArgb = 0xFF4A0000
                    ),
                    TextLayer(
                        name = "Ticker Text",
                        text = "সর্বশেষ আপডেট জানতে পুরো ভিডিও দেখুন • LIVE",
                        fontId = "hind_siliguri",
                        fontSizeSp = 21f,
                        xNorm = 0.5f,
                        yNorm = 0.86f,
                        colorArgb = 0xFFFFFFFF,
                        strokeWidth = 0f,
                        shadowEnabled = false
                    )
                )
            )

            "gaming_clutch", "yt_viral" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Pro Esports Gaming",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = bgOrSample(0xFF14082E, 0xFF3A0CA3),
                layers = listOf(
                    ShapeLayer(
                        name = "Cyber Frame",
                        shapeType = ShapeType.ROUNDED_RECT,
                        xNorm = 0.5f,
                        yNorm = 0.5f,
                        widthNorm = 1.56f,
                        heightNorm = 0.86f,
                        fillColorArgb = 0x1A00E5FF,
                        useGradient = false,
                        strokeColorArgb = 0xAA00E5FF,
                        strokeWidth = 4f,
                        cornerRadius = 26f
                    ),
                    StickerLayer(
                        name = "Crown",
                        stickerType = StickerType.ICON_CROWN,
                        xNorm = 0.5f,
                        yNorm = 0.19f,
                        primaryColorArgb = 0xFFFFB300,
                        sizeNorm = 0.18f
                    ),
                    TextLayer(
                        name = "Gaming Headline",
                        text = "1v4 EPIC CLUTCH!",
                        fontId = "bangers",
                        fontSizeSp = 54f,
                        xNorm = 0.5f,
                        yNorm = 0.48f,
                        useGradient = true,
                        gradientStartArgb = 0xFFFFEA00,
                        gradientEndArgb = 0xFFFF3D00,
                        strokeColorArgb = 0xFF0B0D14,
                        strokeWidth = 10f,
                        depth3d = 7,
                        depth3dColorArgb = 0xFF4A0000,
                        glowEnabled = true,
                        glowColorArgb = 0xFFFF6D00
                    ),
                    TextLayer(
                        name = "Sub Tag",
                        text = "WORLD RECORD GAMEPLAY",
                        fontId = "bebas_neue",
                        fontSizeSp = 26f,
                        xNorm = 0.5f,
                        yNorm = 0.77f,
                        colorArgb = 0xFFFFFFFF,
                        bgEnabled = true,
                        bgColorArgb = 0xE6FF1744,
                        strokeWidth = 0f
                    )
                )
            )

            "sports_final" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Sports Final Highlights",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF022B1C, 0xFF081421, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Stadium Accent",
                        shapeType = ShapeType.HEXAGON,
                        xNorm = 0.82f,
                        yNorm = 0.28f,
                        widthNorm = 0.34f,
                        heightNorm = 0.34f,
                        fillColorArgb = 0xFF00E676,
                        useGradient = true,
                        gradientEndArgb = 0xFF00B0FF
                    ),
                    StickerLayer(
                        name = "Match Badge",
                        stickerType = StickerType.BADGE_LIVE,
                        labelText = "FINAL",
                        xNorm = 0.19f,
                        yNorm = 0.20f,
                        primaryColorArgb = 0xFF00E676,
                        accentColorArgb = 0xFF0B0D14,
                        sizeNorm = 0.22f,
                        rotationDeg = -5f
                    ),
                    TextLayer(
                        name = "Match Title",
                        text = "টানটান উত্তেজনার\nফাইনাল ম্যাচ!",
                        fontId = "noto_bengali",
                        fontSizeSp = 44f,
                        xNorm = 0.48f,
                        yNorm = 0.50f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF002414,
                        strokeWidth = 8f,
                        depth3d = 5,
                        depth3dColorArgb = 0xFF004D29
                    ),
                    TextLayer(
                        name = "Score Pill",
                        text = "HIGHLIGHTS • LAST OVER THRILLER",
                        fontId = "oswald",
                        fontSizeSp = 23f,
                        xNorm = 0.5f,
                        yNorm = 0.82f,
                        colorArgb = 0xFF0B0D14,
                        bgEnabled = true,
                        bgColorArgb = 0xFFFFEA00,
                        strokeWidth = 0f
                    )
                )
            )

            "ent_blockbuster" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "বিনোদন ব্লকবাস্টার",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF2B063B, 0xFF0D0E1A, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Cinema Glow",
                        shapeType = ShapeType.CIRCLE,
                        xNorm = 0.5f,
                        yNorm = 0.5f,
                        widthNorm = 0.85f,
                        heightNorm = 0.85f,
                        fillColorArgb = 0x26FF4D8D,
                        useGradient = true,
                        gradientEndArgb = 0x117C4DFF
                    ),
                    StickerLayer(
                        name = "Star",
                        stickerType = StickerType.ICON_STAR,
                        xNorm = 0.16f,
                        yNorm = 0.24f,
                        primaryColorArgb = 0xFFFFD54F,
                        sizeNorm = 0.16f
                    ),
                    TextLayer(
                        name = "Drama Title",
                        text = "ব্লকবাস্টার রিভিউ",
                        fontId = "hind_siliguri",
                        fontSizeSp = 46f,
                        xNorm = 0.5f,
                        yNorm = 0.44f,
                        useGradient = true,
                        gradientStartArgb = 0xFFFFF8E1,
                        gradientEndArgb = 0xFFFFB300,
                        strokeColorArgb = 0xFF2B063B,
                        strokeWidth = 8f,
                        glowEnabled = true,
                        glowColorArgb = 0xFFE040FB
                    ),
                    TextLayer(
                        name = "Subtitle",
                        text = "MUST WATCH • FULL STORY EXPLAINED",
                        fontId = "montserrat",
                        fontSizeSp = 21f,
                        xNorm = 0.5f,
                        yNorm = 0.74f,
                        colorArgb = 0xFFFFFFFF,
                        bgEnabled = true,
                        bgColorArgb = 0xCCFF4D8D,
                        strokeWidth = 0f
                    )
                )
            )

            "tech_review" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Tech Gadget Review",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = bgOrSample(0xFF071324, 0xFF102A43),
                layers = listOf(
                    StickerLayer(
                        name = "NEW Badge",
                        stickerType = StickerType.BADGE_NEW,
                        labelText = "2026 PRO",
                        xNorm = 0.20f,
                        yNorm = 0.20f,
                        primaryColorArgb = 0xFF00E5FF,
                        accentColorArgb = 0xFF0B0D14,
                        sizeNorm = 0.23f
                    ),
                    StickerLayer(
                        name = "Arrow",
                        stickerType = StickerType.ICON_ARROW_RED,
                        xNorm = 0.52f,
                        yNorm = 0.72f,
                        primaryColorArgb = 0xFFFF1744,
                        sizeNorm = 0.20f,
                        rotationDeg = -18f
                    ),
                    TextLayer(
                        name = "Tech Headline",
                        text = "HIDDEN\nAI POWER!",
                        fontId = "anton",
                        fontSizeSp = 50f,
                        xNorm = 0.30f,
                        yNorm = 0.54f,
                        useGradient = true,
                        gradientStartArgb = 0xFFFFFFFF,
                        gradientEndArgb = 0xFF00E5FF,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 9f,
                        glowEnabled = true,
                        glowColorArgb = 0xFF00E5FF
                    )
                )
            )

            "edu_masterclass" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Education Masterclass",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF0F205C, 0xFF0077CC, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Clean Card",
                        shapeType = ShapeType.ROUNDED_RECT,
                        xNorm = 0.5f,
                        yNorm = 0.5f,
                        widthNorm = 1.48f,
                        heightNorm = 0.78f,
                        fillColorArgb = 0x22FFFFFF,
                        useGradient = false,
                        strokeColorArgb = 0xAA64FFDA,
                        strokeWidth = 3f,
                        cornerRadius = 28f
                    ),
                    StickerLayer(
                        name = "Verified",
                        stickerType = StickerType.ICON_VERIFIED,
                        xNorm = 0.85f,
                        yNorm = 0.22f,
                        primaryColorArgb = 0xFF00E676,
                        accentColorArgb = 0xFF0B0D14,
                        sizeNorm = 0.16f
                    ),
                    TextLayer(
                        name = "Edu Title",
                        text = "সহজে শিখুন\n১টি ভিডিওতে!",
                        fontId = "noto_bengali",
                        fontSizeSp = 44f,
                        xNorm = 0.46f,
                        yNorm = 0.46f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF08143D,
                        strokeWidth = 7f,
                        depth3d = 4,
                        depth3dColorArgb = 0xFF08143D
                    ),
                    TextLayer(
                        name = "Tag",
                        text = "COMPLETE STEP-BY-STEP GUIDE",
                        fontId = "poppins",
                        fontSizeSp = 20f,
                        xNorm = 0.5f,
                        yNorm = 0.80f,
                        colorArgb = 0xFF0B0D14,
                        bgEnabled = true,
                        bgColorArgb = 0xFF64FFDA,
                        strokeWidth = 0f
                    )
                )
            )

            "biz_blueprint" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Business & Finance",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF0D0E12, 0xFF2A2115, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Gold Accent",
                        shapeType = ShapeType.RECT,
                        xNorm = 0.5f,
                        yNorm = 0.14f,
                        widthNorm = 1.6f,
                        heightNorm = 0.04f,
                        fillColorArgb = 0xFFFFB300,
                        useGradient = true,
                        gradientEndArgb = 0xFFFFEA00
                    ),
                    TextLayer(
                        name = "Biz Headline",
                        text = "SMART INCOME\nBLUEPRINT",
                        fontId = "anton",
                        fontSizeSp = 50f,
                        xNorm = 0.5f,
                        yNorm = 0.46f,
                        useGradient = true,
                        gradientStartArgb = 0xFFFFF8E1,
                        gradientEndArgb = 0xFFFFB300,
                        strokeColorArgb = 0xFF1A1200,
                        strokeWidth = 8f,
                        embossEnabled = true,
                        depth3d = 5,
                        depth3dColorArgb = 0xFF3E2723
                    ),
                    TextLayer(
                        name = "Sub Caption",
                        text = "PRO STRATEGY • 2026",
                        fontId = "space_grotesk",
                        fontSizeSp = 22f,
                        xNorm = 0.5f,
                        yNorm = 0.78f,
                        colorArgb = 0xFFFFEA00,
                        bgEnabled = true,
                        bgColorArgb = 0xCC1E2233,
                        strokeWidth = 0f
                    )
                )
            )

            "podcast_talk" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Podcast & Talk Show",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF1E1233, 0xFF3F102B, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Speech Bubble",
                        shapeType = ShapeType.SPEECH_BUBBLE,
                        xNorm = 0.80f,
                        yNorm = 0.28f,
                        widthNorm = 0.30f,
                        heightNorm = 0.26f,
                        fillColorArgb = 0xFFFF4D8D,
                        useGradient = true,
                        gradientEndArgb = 0xFFFF6D00
                    ),
                    TextLayer(
                        name = "Episode Pill",
                        text = "PODCAST EP #42",
                        fontId = "jetbrains_mono",
                        fontSizeSp = 20f,
                        xNorm = 0.24f,
                        yNorm = 0.22f,
                        colorArgb = 0xFFFFFFFF,
                        bgEnabled = true,
                        bgColorArgb = 0xCC7C4DFF,
                        strokeWidth = 0f
                    ),
                    TextLayer(
                        name = "Main Quote",
                        text = "THE UNTOLD\nTRUTH!",
                        fontId = "bebas_neue",
                        fontSizeSp = 54f,
                        xNorm = 0.42f,
                        yNorm = 0.58f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 8f,
                        glowEnabled = true,
                        glowColorArgb = 0xFFFF4D8D
                    )
                )
            )

            "food_recipe" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Food Vlog & Recipe",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF4A1400, 0xFFB83B00, 135f),
                layers = listOf(
                    StickerLayer(
                        name = "HOT Tag",
                        stickerType = StickerType.BADGE_HOT,
                        labelText = "100% TASTY",
                        xNorm = 0.24f,
                        yNorm = 0.22f,
                        primaryColorArgb = 0xFFFFEA00,
                        accentColorArgb = 0xFF1A0000,
                        sizeNorm = 0.26f
                    ),
                    TextLayer(
                        name = "Script Title",
                        text = "Secret Recipe",
                        fontId = "pacifico",
                        fontSizeSp = 48f,
                        xNorm = 0.5f,
                        yNorm = 0.50f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF3E1100,
                        strokeWidth = 8f,
                        shadowEnabled = true
                    ),
                    TextLayer(
                        name = "Bangla Recipe Sub",
                        text = "মাত্র ৫ মিনিটে ঘরে তৈরি করুন!",
                        fontId = "hind_siliguri",
                        fontSizeSp = 24f,
                        xNorm = 0.5f,
                        yNorm = 0.78f,
                        colorArgb = 0xFFFFFFFF,
                        bgEnabled = true,
                        bgColorArgb = 0xE6FF1744,
                        strokeWidth = 0f
                    )
                )
            )

            "motivation_quote", "insta_quote" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Motivation & Quote",
                aspectRatio = AspectRatioPreset.SQUARE,
                background = CanvasBackground.Gradient(0xFF0D1B2A, 0xFF1B263B, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Border Frame",
                        shapeType = ShapeType.ROUNDED_RECT,
                        xNorm = 0.5f,
                        yNorm = 0.5f,
                        widthNorm = 0.84f,
                        heightNorm = 0.84f,
                        fillColorArgb = 0x1600E5FF,
                        useGradient = false,
                        strokeColorArgb = 0x9964FFDA,
                        strokeWidth = 4f,
                        cornerRadius = 30f
                    ),
                    TextLayer(
                        name = "Quote Title",
                        text = "NEVER\nGIVE UP",
                        fontId = "anton",
                        fontSizeSp = 52f,
                        xNorm = 0.5f,
                        yNorm = 0.44f,
                        useGradient = true,
                        gradientStartArgb = 0xFF00E5FF,
                        gradientEndArgb = 0xFF64FFDA,
                        strokeWidth = 0f,
                        glowEnabled = true,
                        glowColorArgb = 0xFF00E5FF,
                        depth3d = 4,
                        depth3dColorArgb = 0xFF052030
                    ),
                    TextLayer(
                        name = "Sub Quote",
                        text = "স্বপ্ন দেখো, পরিশ্রম করো, জয় তোমারই হবে।",
                        fontId = "hind_siliguri",
                        fontSizeSp = 21f,
                        xNorm = 0.5f,
                        yNorm = 0.72f,
                        colorArgb = 0xFFE2E8F0,
                        strokeWidth = 0f
                    )
                )
            )

            "bangla_biz_viral" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "বাংলা বিজনেস থাম্বনেইল",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF190306, 0xFF5A060B, 145f),
                layers = listOf(
                    ShapeLayer(
                        name = "Sunburst Glow",
                        shapeType = ShapeType.SUNBURST,
                        xNorm = 0.68f,
                        yNorm = 0.48f,
                        widthNorm = 0.95f,
                        heightNorm = 0.95f,
                        fillColorArgb = 0x55FFEA00,
                        useGradient = true,
                        gradientEndArgb = 0x11FF4500
                    ),
                    ShapeLayer(
                        name = "Subject Spotlight",
                        shapeType = ShapeType.CIRCLE,
                        xNorm = 0.24f,
                        yNorm = 0.56f,
                        widthNorm = 0.48f,
                        heightNorm = 0.48f,
                        fillColorArgb = 0x33FFFFFF,
                        useGradient = false,
                        strokeColorArgb = 0xAAFFEA00,
                        strokeWidth = 3f
                    ),
                    TextLayer(
                        name = "Slant Red Banner",
                        text = "অল্প পুঁজিতে",
                        fontId = "noto_bengali",
                        fontSizeSp = 40f,
                        xNorm = 0.64f,
                        yNorm = 0.34f,
                        colorArgb = 0xFFFFFFFF,
                        strokeWidth = 0f,
                        bgEnabled = true,
                        bgColorArgb = 0xFFE60023,
                        bgPadding = 18f,
                        bgCornerRadius = 10f,
                        skewX = -0.16f,
                        rotationDeg = -3f,
                        shadowEnabled = true
                    ),
                    TextLayer(
                        name = "Bold Yellow Headline",
                        text = "ব্যবসার দারুণ আইডিয়া!",
                        fontId = "hind_siliguri",
                        fontSizeSp = 38f,
                        xNorm = 0.62f,
                        yNorm = 0.56f,
                        colorArgb = 0xFFFFEA00,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 9f,
                        depth3d = 5,
                        depth3dColorArgb = 0xFF3A0000,
                        skewX = -0.12f,
                        rotationDeg = -2f
                    ),
                    TextLayer(
                        name = "Bottom Hook",
                        text = "জীবন বদলে দেওয়ার মতো • বিস্তারিত দেখুন",
                        fontId = "hind_siliguri",
                        fontSizeSp = 21f,
                        xNorm = 0.62f,
                        yNorm = 0.78f,
                        colorArgb = 0xFF0B0D14,
                        bgEnabled = true,
                        bgColorArgb = 0xFFFFEA00,
                        strokeWidth = 0f,
                        skewX = -0.10f
                    )
                )
            )

            "ctr_giant_text" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "High-CTR Giant Text",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF141800, 0xFF090B0E, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Comic Rays",
                        shapeType = ShapeType.SUNBURST,
                        xNorm = 0.5f,
                        yNorm = 0.5f,
                        widthNorm = 1.6f,
                        heightNorm = 1.6f,
                        fillColorArgb = 0x33C6FF00,
                        useGradient = true,
                        gradientEndArgb = 0x05000000
                    ),
                    TextLayer(
                        name = "Giant BG Text",
                        text = "SECRETS",
                        fontId = "anton",
                        fontSizeSp = 92f,
                        xNorm = 0.5f,
                        yNorm = 0.36f,
                        useGradient = true,
                        gradientStartArgb = 0xFFEEFF41,
                        gradientEndArgb = 0xFF76FF03,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 10f,
                        depth3d = 6,
                        depth3dColorArgb = 0xFF1B3000
                    ),
                    ShapeLayer(
                        name = "Slanted Accent Bar",
                        shapeType = ShapeType.RIBBON_BAR,
                        xNorm = 0.5f,
                        yNorm = 0.70f,
                        widthNorm = 1.15f,
                        heightNorm = 0.22f,
                        fillColorArgb = 0xFFD90429,
                        useGradient = true,
                        gradientEndArgb = 0xFFFF1744,
                        shadowEnabled = true
                    ),
                    TextLayer(
                        name = "Foreground Bar Text",
                        text = "PRICE ACTION PRO",
                        fontId = "anton",
                        fontSizeSp = 40f,
                        xNorm = 0.5f,
                        yNorm = 0.70f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 6f,
                        skewX = -0.14f
                    ),
                    StickerLayer(
                        name = "CTR Tag",
                        stickerType = StickerType.BADGE_HOT,
                        labelText = "10X CTR",
                        xNorm = 0.16f,
                        yNorm = 0.18f,
                        primaryColorArgb = 0xFF00E676,
                        accentColorArgb = 0xFF0B0D14,
                        sizeNorm = 0.21f,
                        rotationDeg = -6f
                    )
                )
            )

            "viral_12_style" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Viral Studio Spotlight",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF0D0E16, 0xFF28120A, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Orange Spotlight",
                        shapeType = ShapeType.CIRCLE,
                        xNorm = 0.72f,
                        yNorm = 0.52f,
                        widthNorm = 0.72f,
                        heightNorm = 0.72f,
                        fillColorArgb = 0x44FF6D00,
                        useGradient = true,
                        gradientEndArgb = 0x05FF1744
                    ),
                    StickerLayer(
                        name = "Play Icon",
                        stickerType = StickerType.ICON_PLAY,
                        xNorm = 0.16f,
                        yNorm = 0.20f,
                        primaryColorArgb = 0xFFFF1744,
                        accentColorArgb = 0xFFFFFFFF,
                        sizeNorm = 0.18f,
                        rotationDeg = -10f
                    ),
                    TextLayer(
                        name = "5X Pill",
                        text = "5X MORE VIEWS",
                        fontId = "montserrat",
                        fontSizeSp = 24f,
                        xNorm = 0.34f,
                        yNorm = 0.32f,
                        colorArgb = 0xFF0B0D14,
                        bgEnabled = true,
                        bgColorArgb = 0xFFFFFFFF,
                        strokeWidth = 0f,
                        rotationDeg = -4f,
                        skewX = -0.10f
                    ),
                    TextLayer(
                        name = "Big Hook",
                        text = "EYE CATCHY\nTHUMBNAIL!",
                        fontId = "anton",
                        fontSizeSp = 48f,
                        xNorm = 0.38f,
                        yNorm = 0.62f,
                        useGradient = true,
                        gradientStartArgb = 0xFFFFEA00,
                        gradientEndArgb = 0xFFFF6D00,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 9f,
                        depth3d = 6,
                        depth3dColorArgb = 0xFF3A1200,
                        rotationDeg = -3f
                    )
                )
            )

            "shorts_retro_poster" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Shorts Retro Poster",
                aspectRatio = AspectRatioPreset.STORY_REEL,
                background = CanvasBackground.Gradient(0xFF031914, 0xFF043B2C, 180f),
                layers = listOf(
                    ShapeLayer(
                        name = "Neon Ring",
                        shapeType = ShapeType.RING,
                        xNorm = 0.5f,
                        yNorm = 0.64f,
                        widthNorm = 0.72f,
                        heightNorm = 0.72f,
                        fillColorArgb = 0x3364FFDA,
                        useGradient = true,
                        gradientEndArgb = 0x1100E5FF
                    ),
                    TextLayer(
                        name = "Top Label",
                        text = "Youtube",
                        fontId = "poppins",
                        fontSizeSp = 34f,
                        xNorm = 0.5f,
                        yNorm = 0.16f,
                        colorArgb = 0xFF64FFDA,
                        strokeWidth = 0f,
                        glowEnabled = true,
                        glowColorArgb = 0xFF00E676,
                        isAllCaps = false
                    ),
                    TextLayer(
                        name = "Main Poster Title",
                        text = "THUMBNAIL",
                        fontId = "anton",
                        fontSizeSp = 60f,
                        xNorm = 0.5f,
                        yNorm = 0.28f,
                        useGradient = true,
                        gradientStartArgb = 0xFFFFEA00,
                        gradientEndArgb = 0xFFFF9100,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 8f,
                        depth3d = 5,
                        depth3dColorArgb = 0xFF002419,
                        skewX = -0.10f
                    ),
                    TextLayer(
                        name = "Sub Word",
                        text = "DESIGN",
                        fontId = "anton",
                        fontSizeSp = 44f,
                        xNorm = 0.5f,
                        yNorm = 0.39f,
                        colorArgb = 0xFFFFFFFF,
                        strokeWidth = 0f,
                        skewX = -0.12f
                    ),
                    StickerLayer(
                        name = "Fire",
                        stickerType = StickerType.ICON_FIRE,
                        xNorm = 0.18f,
                        yNorm = 0.68f,
                        sizeNorm = 0.18f
                    ),
                    TextLayer(
                        name = "CTA Pill",
                        text = "PRO-LEVEL RESULTS",
                        fontId = "space_grotesk",
                        fontSizeSp = 18f,
                        xNorm = 0.5f,
                        yNorm = 0.88f,
                        colorArgb = 0xFF0B0D14,
                        bgEnabled = true,
                        bgColorArgb = 0xFFFFFFFF,
                        strokeWidth = 0f
                    )
                )
            )

            "vector_logo_flame" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Abstract Flame Logo",
                aspectRatio = AspectRatioPreset.SQUARE,
                background = CanvasBackground.Gradient(0xFF1F2633, 0xFF151922, 135f),
                layers = listOf(
                    ShapeLayer(
                        name = "Outer Violet Wing",
                        shapeType = ShapeType.LEAF_PETAL,
                        xNorm = 0.35f,
                        yNorm = 0.50f,
                        widthNorm = 0.34f,
                        heightNorm = 0.54f,
                        rotationDeg = -28f,
                        fillColorArgb = 0xFF6C5CE7,
                        useGradient = true,
                        gradientEndArgb = 0xFF00CEC9,
                        strokeColorArgb = 0xFF151922,
                        strokeWidth = 7f,
                        shadowEnabled = true
                    ),
                    ShapeLayer(
                        name = "Teal Core Petal",
                        shapeType = ShapeType.LEAF_PETAL,
                        xNorm = 0.46f,
                        yNorm = 0.43f,
                        widthNorm = 0.26f,
                        heightNorm = 0.48f,
                        rotationDeg = -8f,
                        fillColorArgb = 0xFF00D2D3,
                        useGradient = true,
                        gradientEndArgb = 0xFF2E86DE,
                        strokeColorArgb = 0xFF151922,
                        strokeWidth = 7f
                    ),
                    ShapeLayer(
                        name = "Golden Crest",
                        shapeType = ShapeType.CRESCENT,
                        xNorm = 0.57f,
                        yNorm = 0.37f,
                        widthNorm = 0.42f,
                        heightNorm = 0.46f,
                        rotationDeg = 22f,
                        fillColorArgb = 0xFFFFD32A,
                        useGradient = true,
                        gradientEndArgb = 0xFFFF9F1A,
                        strokeColorArgb = 0xFF151922,
                        strokeWidth = 7f
                    ),
                    ShapeLayer(
                        name = "Peach Flame Swoop",
                        shapeType = ShapeType.LEAF_PETAL,
                        xNorm = 0.58f,
                        yNorm = 0.58f,
                        widthNorm = 0.28f,
                        heightNorm = 0.52f,
                        rotationDeg = 32f,
                        fillColorArgb = 0xFFFF9F43,
                        useGradient = true,
                        gradientEndArgb = 0xFFFFE0B2,
                        strokeColorArgb = 0xFF151922,
                        strokeWidth = 7f,
                        shadowEnabled = true
                    ),
                    TextLayer(
                        name = "Brand Name",
                        text = "AURA STUDIO",
                        fontId = "space_grotesk",
                        fontSizeSp = 22f,
                        xNorm = 0.5f,
                        yNorm = 0.88f,
                        colorArgb = 0xFFE2E8F0,
                        letterSpacing = 0.28f,
                        strokeWidth = 0f,
                        shadowEnabled = false
                    )
                )
            )

            "minimal_monogram_logo" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Minimal Monogram Logo",
                aspectRatio = AspectRatioPreset.SQUARE,
                background = CanvasBackground.Solid(0xFFF5F3F0),
                layers = listOf(
                    ShapeLayer(
                        name = "Top Arch",
                        shapeType = ShapeType.HALF_CIRCLE,
                        xNorm = 0.5f,
                        yNorm = 0.36f,
                        widthNorm = 0.30f,
                        heightNorm = 0.30f,
                        fillColorArgb = 0xFF111318,
                        useGradient = false
                    ),
                    ShapeLayer(
                        name = "Lower Ring Mark",
                        shapeType = ShapeType.RING,
                        xNorm = 0.5f,
                        yNorm = 0.46f,
                        widthNorm = 0.28f,
                        heightNorm = 0.28f,
                        fillColorArgb = 0xFF111318,
                        useGradient = false
                    ),
                    TextLayer(
                        name = "Monogram Letter",
                        text = "R",
                        fontId = "playfair",
                        fontSizeSp = 54f,
                        xNorm = 0.5f,
                        yNorm = 0.68f,
                        colorArgb = 0xFF111318,
                        strokeWidth = 0f,
                        shadowEnabled = false
                    ),
                    TextLayer(
                        name = "Brand Sub",
                        text = "MINIMAL STUDIO",
                        fontId = "montserrat",
                        fontSizeSp = 15f,
                        xNorm = 0.5f,
                        yNorm = 0.84f,
                        colorArgb = 0xFF475569,
                        letterSpacing = 0.26f,
                        strokeWidth = 0f,
                        shadowEnabled = false
                    )
                )
            )

            "story_reel" -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Story / Reel 9:16",
                aspectRatio = AspectRatioPreset.STORY_REEL,
                background = CanvasBackground.Gradient(0xFFFF512F, 0xFFDD2476, 135f),
                layers = listOf(
                    StickerLayer(
                        name = "LIVE Tag",
                        stickerType = StickerType.BADGE_LIVE,
                        labelText = "LIVE NOW",
                        xNorm = 0.5f,
                        yNorm = 0.24f,
                        primaryColorArgb = 0xFF0B0D14,
                        accentColorArgb = 0xFFFFEA00,
                        sizeNorm = 0.28f
                    ),
                    TextLayer(
                        name = "Story Title",
                        text = "SWIPE UP\nFOR MORE",
                        fontId = "bebas_neue",
                        fontSizeSp = 50f,
                        xNorm = 0.5f,
                        yNorm = 0.52f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF1A0010,
                        strokeWidth = 8f,
                        depth3d = 5,
                        depth3dColorArgb = 0xFF2B0018
                    )
                )
            )

            else -> CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Untitled Canvas",
                aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                background = CanvasBackground.Gradient(0xFF101322, 0xFF1E2942, 135f),
                layers = listOf(
                    TextLayer(
                        name = "Title Text",
                        text = "DOUBLE TAP\nTO EDIT",
                        fontId = "anton",
                        fontSizeSp = 44f,
                        xNorm = 0.5f,
                        yNorm = 0.5f,
                        colorArgb = 0xFFFFFFFF,
                        strokeColorArgb = 0xFF000000,
                        strokeWidth = 7f
                    )
                )
            )
        }
    }
}

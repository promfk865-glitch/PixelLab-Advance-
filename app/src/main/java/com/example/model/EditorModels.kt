package com.example.model

import java.util.UUID

enum class EditorMode {
    BEGINNER,
    ADVANCED
}

enum class AspectRatioPreset(
    val id: String,
    val label: String,
    val ratioW: Float,
    val ratioH: Float,
    val defaultExportWidth: Int,
    val defaultExportHeight: Int
) {
    YOUTUBE_THUMB("yt_thumb", "16:9 YouTube", 16f, 9f, 1920, 1080),
    SQUARE("square", "1:1 Post", 1f, 1f, 1440, 1440),
    STORY_REEL("story", "9:16 Story", 9f, 16f, 1080, 1920),
    PORTRAIT_4_5("portrait", "4:5 Feed", 4f, 5f, 1440, 1800),
    CLASSIC_4_3("classic", "4:3 Card", 4f, 3f, 1600, 1200),
    BANNER_WIDE("banner", "21:9 Banner", 21f, 9f, 2520, 1080)
}

enum class TemplateCategory(val label: String, val bnLabel: String) {
    ALL("All", "সবগুলো"),
    NEWS("News", "নিউজ"),
    GAMING("Gaming", "গেমিং"),
    SPORTS("Sports", "খেলাধুলা"),
    ENTERTAINMENT("Entertainment", "বিনোদন"),
    TECH("Tech", "টেক"),
    EDUCATION("Education", "শিক্ষা"),
    BUSINESS("Business", "বিজনেস"),
    PODCAST("Podcast", "পডকাস্ট"),
    FOOD("Food", "ফুড"),
    MOTIVATION("Motivation", "মোটিভেশন"),
    LOGO("Logo", "লোগো ডিজাইন")
}

data class DemoTemplateMeta(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: TemplateCategory,
    val badgeText: String,
    val accentColorArgb: Long,
    val sampleDrawableRes: Int? = null
)

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    PNG("PNG (Lossless + Alpha)", "png", "image/png"),
    JPEG("JPEG (High Quality)", "jpg", "image/jpeg"),
    WEBP("WEBP (Ultra Crisp)", "webp", "image/webp")
}

enum class ExportResolution(val label: String, val multiplier: Float, val maxDimension: Int) {
    HD_720("720p HD", 0.67f, 1280),
    FHD_1080("1080p Full HD", 1.0f, 1920),
    QHD_2K("2K QHD", 1.5f, 2560),
    UHD_4K("4K Ultra HD", 2.0f, 3840)
}

enum class TextAlignOption { LEFT, CENTER, RIGHT }

enum class ShapeType(val label: String) {
    RECT("Rectangle"),
    ROUNDED_RECT("Rounded"),
    CIRCLE("Circle"),
    TRIANGLE("Triangle"),
    STAR("Star"),
    ARROW("Arrow"),
    SPEECH_BUBBLE("Bubble"),
    HEXAGON("Hexagon"),
    BADGE("Burst"),
    HEART("Heart"),
    SUNBURST("Sunburst"),
    CRESCENT("Crescent"),
    LEAF_PETAL("Leaf/Flame"),
    RING("Ring"),
    HALF_CIRCLE("Half Circle"),
    RIBBON_BAR("Slant Bar"),
    DIAMOND("Diamond"),
    SHIELD("Shield")
}

enum class PhotoShapeMode(val label: String) {
    PHOTO_IN_SHAPE("Photo in Shape"),
    SILHOUETTE_SHAPE("Solid Shape"),
    OUTLINE_STAMP("Bold Outline")
}

enum class StickerType(val label: String, val defaultText: String) {
    BADGE_LIVE("LIVE Badge", "LIVE"),
    BADGE_NEW("NEW Tag", "NEW"),
    BADGE_HOT("HOT Deal", "HOT"),
    BADGE_SUB("Subscribe", "SUBSCRIBE"),
    ICON_PLAY("Play Button", "▶"),
    ICON_FIRE("Fire Burst", "🔥"),
    ICON_CROWN("Crown", "👑"),
    ICON_VERIFIED("Verified", "✓"),
    ICON_STAR("Star Glow", "★"),
    ICON_ARROW_RED("Pointer Arrow", "➜")
}

enum class ImageCropShape(val label: String) {
    NONE("Original"),
    CIRCLE("Circle"),
    ROUNDED("Rounded"),
    DIAMOND("Diamond")
}

sealed interface CanvasBackground {
    data class Solid(val colorArgb: Long) : CanvasBackground
    data class Gradient(
        val startColorArgb: Long,
        val endColorArgb: Long,
        val angleDeg: Float = 135f
    ) : CanvasBackground
    data object Transparent : CanvasBackground
    data class Image(
        val imagePath: String,
        val dimAlpha: Float = 0f,
        val blurRadius: Float = 0f
    ) : CanvasBackground
}

data class DrawPoint(val xNorm: Float, val yNorm: Float)

data class DrawStroke(
    val points: List<DrawPoint>,
    val colorArgb: Long,
    val widthNorm: Float,
    val isGlow: Boolean = false
)

sealed interface EditorLayer {
    val id: String
    val name: String
    val xNorm: Float
    val yNorm: Float
    val scale: Float
    val rotationDeg: Float
    val opacity: Float
    val isVisible: Boolean
    val isLocked: Boolean
    val flipH: Boolean
    val flipV: Boolean
}

data class TextLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Text",
    override val xNorm: Float = 0.5f,
    override val yNorm: Float = 0.5f,
    override val scale: Float = 1.0f,
    override val rotationDeg: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val flipH: Boolean = false,
    override val flipV: Boolean = false,
    val text: String = "PIXELCRAFT",
    val fontId: String = "anton",
    val fontSizeSp: Float = 44f,
    val colorArgb: Long = 0xFFFFFFFF,
    val useGradient: Boolean = false,
    val gradientStartArgb: Long = 0xFF00E5FF,
    val gradientEndArgb: Long = 0xFFFF4D8D,
    val gradientAngle: Float = 45f,
    val alignment: TextAlignOption = TextAlignOption.CENTER,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isAllCaps: Boolean = false,
    val letterSpacing: Float = 0.02f,
    val lineSpacingMultiplier: Float = 1.15f,
    val strokeColorArgb: Long = 0xFF000000,
    val strokeWidth: Float = 6f,
    val shadowEnabled: Boolean = true,
    val shadowColorArgb: Long = 0xCC000000,
    val shadowBlur: Float = 12f,
    val shadowDx: Float = 4f,
    val shadowDy: Float = 6f,
    val glowEnabled: Boolean = false,
    val glowColorArgb: Long = 0xFF00E5FF,
    val glowRadius: Float = 18f,
    val depth3d: Int = 0,
    val depth3dColorArgb: Long = 0xFF1A1D2E,
    val embossEnabled: Boolean = false,
    val bgEnabled: Boolean = false,
    val bgColorArgb: Long = 0xCCFF4D8D,
    val bgPadding: Float = 16f,
    val bgCornerRadius: Float = 14f,
    val perspectiveX: Float = 0f,
    val perspectiveY: Float = 0f,
    val curveAngle: Float = 0f,
    val skewX: Float = 0f
) : EditorLayer

data class ShapeLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Shape",
    override val xNorm: Float = 0.5f,
    override val yNorm: Float = 0.5f,
    override val scale: Float = 1.0f,
    override val rotationDeg: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val flipH: Boolean = false,
    override val flipV: Boolean = false,
    val shapeType: ShapeType = ShapeType.ROUNDED_RECT,
    val widthNorm: Float = 0.34f,
    val heightNorm: Float = 0.24f,
    val fillColorArgb: Long = 0xFF00E5FF,
    val useGradient: Boolean = true,
    val gradientEndArgb: Long = 0xFF7C4DFF,
    val strokeColorArgb: Long = 0xFFFFFFFF,
    val strokeWidth: Float = 0f,
    val cornerRadius: Float = 24f,
    val shadowEnabled: Boolean = false
) : EditorLayer

data class StickerLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Sticker",
    override val xNorm: Float = 0.5f,
    override val yNorm: Float = 0.5f,
    override val scale: Float = 1.0f,
    override val rotationDeg: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val flipH: Boolean = false,
    override val flipV: Boolean = false,
    val stickerType: StickerType = StickerType.BADGE_LIVE,
    val labelText: String = stickerType.defaultText,
    val primaryColorArgb: Long = 0xFFFF1744,
    val accentColorArgb: Long = 0xFFFFFFFF,
    val sizeNorm: Float = 0.26f
) : EditorLayer

data class ImageLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Image",
    override val xNorm: Float = 0.5f,
    override val yNorm: Float = 0.5f,
    override val scale: Float = 1.0f,
    override val rotationDeg: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val flipH: Boolean = false,
    override val flipV: Boolean = false,
    val imagePath: String,
    val widthNorm: Float = 0.55f,
    val heightNorm: Float = 0.55f,
    val cropShape: ImageCropShape = ImageCropShape.NONE,
    val brightness: Float = 0f,      // -1f..1f
    val contrast: Float = 1f,        // 0.2f..2f
    val saturation: Float = 1f,      // 0f..2f
    val hue: Float = 0f,             // -180f..180f
    val vignette: Float = 0f,        // 0f..1f
    val tintColorArgb: Long = 0xFF00E5FF,
    val tintAlpha: Float = 0f,
    val strokeColorArgb: Long = 0xFFFFFFFF,
    val strokeWidth: Float = 0f,
    val shadowEnabled: Boolean = false,
    val shadowBlur: Float = 14f,
    val rimGlowEnabled: Boolean = false,
    val rimGlowColorArgb: Long = 0xFFFFFFFF,
    val maskShapeType: ShapeType? = null,
    val photoShapeMode: PhotoShapeMode = PhotoShapeMode.PHOTO_IN_SHAPE,
    val shapeSquareAspect: Boolean = true,
    val shapeCornerRadius: Float = 24f,
    val shapeBoldness: Float = 0f,
    val shapeThreshold: Float = 0.52f,
    val shapeInvert: Boolean = false,
    val shapeTintEnabled: Boolean = false,
    val shapeFillColorArgb: Long = 0xFF00E5FF
) : EditorLayer

fun ImageLayer.effectiveMaskShape(): ShapeType? = maskShapeType ?: when (cropShape) {
    ImageCropShape.NONE -> null
    ImageCropShape.CIRCLE -> ShapeType.CIRCLE
    ImageCropShape.ROUNDED -> ShapeType.ROUNDED_RECT
    ImageCropShape.DIAMOND -> ShapeType.DIAMOND
}

data class DrawingLayer(
    override val id: String = UUID.randomUUID().toString(),
    override val name: String = "Drawing",
    override val xNorm: Float = 0.5f,
    override val yNorm: Float = 0.5f,
    override val scale: Float = 1.0f,
    override val rotationDeg: Float = 0f,
    override val opacity: Float = 1f,
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val flipH: Boolean = false,
    override val flipV: Boolean = false,
    val strokes: List<DrawStroke> = emptyList()
) : EditorLayer

data class CanvasProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Untitled Design",
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.YOUTUBE_THUMB,
    val background: CanvasBackground = CanvasBackground.Gradient(0xFF101322, 0xFF1E2942, 135f),
    val layers: List<EditorLayer> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class DetectedElementType(val label: String) {
    TEXT("Text"),
    LOGO("Logo"),
    PERSON("Person / Subject"),
    OBJECT("Object / Icon"),
    BADGE("Badge / Graphic")
}

data class DetectedElement(
    val id: String = UUID.randomUUID().toString(),
    val type: DetectedElementType,
    val label: String,
    val extractedText: String = "",
    val colorHex: String = "#FFFFFF",
    val ymin: Int, // 0..1000
    val xmin: Int, // 0..1000
    val ymax: Int, // 0..1000
    val xmax: Int, // 0..1000
    val isDeleted: Boolean = false,
    val isSeparated: Boolean = false
)

enum class BrushMode {
    MANUAL,
    AUTO_SMART
}

data class NormalizedBrushStroke(
    val points: List<DrawPoint>,
    val radiusNorm: Float
)

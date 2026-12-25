package com.bananaflow.depthstudio.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// HUD settings models shared by the depth and pool modes (mirrors iOS HUDSettings.swift,
// PoolHUDSettings.swift, HUDStyle.swift and the presets in StudioShared.swift).

val hudJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

@Serializable
data class HUDPoint(val x: Double, val y: Double)

@Serializable
data class HUDTransform(
    val scale: Double = 1.0,
    val rotation: Double = 0.0,
    /**
     * 1.11 (iOS 1.9, V2 item 01): the depth chart's own width and height, as fractions of the
     * frame before 字體大小 × 大小 (`DepthProfileBox`). null (every setting and preset saved
     * before, and every other field) = the chart's original size.
     */
    val width: Double? = null,
    val height: Double? = null,
)

/** Keeps a width and height only on the depth chart, within range (old settings have none). */
internal fun Map<String, HUDTransform>.withChartBox(chartId: String?): Map<String, HUDTransform> = mapValues { (id, t) ->
    if (id == chartId) {
        t.copy(width = t.width?.let { DepthProfileBox.clampedWidth(it) }, height = t.height?.let { DepthProfileBox.clampedHeight(it) })
    } else if (t.width != null || t.height != null) t.copy(width = null, height = null) else t
}

/** An RGBA colour (0...1). */
@Serializable
data class HUDColor(val red: Double, val green: Double, val blue: Double, val alpha: Double = 1.0) {
    fun opacity(value: Double): HUDColor = copy(alpha = unit(alpha * value))

    /** 0xAARRGGBB for android.graphics. */
    val argb: Int
        get() = ((unit(alpha) * 255).roundedAway().toInt() shl 24) or
            ((unit(red) * 255).roundedAway().toInt() shl 16) or
            ((unit(green) * 255).roundedAway().toInt() shl 8) or
            (unit(blue) * 255).roundedAway().toInt()

    companion object {
        val WHITE = HUDColor(1.0, 1.0, 1.0)
        val CYAN = HUDColor(0.38, 0.91, 1.0)
        val CHART_CYAN = HUDColor(0.44, 0.93, 1.0)
        val MUTED = HUDColor(0.75, 0.92, 0.97)
        val YELLOW = HUDColor(1.0, 0.80, 0.35)
        val GRID_LINE = HUDColor(0.63, 0.88, 0.94, 0.28)
        val BLACK = HUDColor(0.0, 0.0, 0.0)

        fun unit(value: Double): Double = if (value.isFinite()) value.clamp(0.0, 1.0) else 1.0

        fun fromArgb(argb: Int): HUDColor = HUDColor(
            ((argb shr 16) and 0xFF) / 255.0, ((argb shr 8) and 0xFF) / 255.0, (argb and 0xFF) / 255.0,
            ((argb ushr 24) and 0xFF) / 255.0,
        )
    }
}

/** The user's look for one HUD field (字體顏色、陰影、對比). The default is the original look. */
@Serializable
data class HUDItemStyle(val color: HUDColor? = null, val shadow: Double = 0.0, val contrast: Double = 1.0) {
    val isDefault: Boolean get() = this == HUDItemStyle()

    val sanitized: HUDItemStyle
        get() = copy(
            shadow = if (shadow.isFinite()) shadow.clamp(SHADOW_MIN, SHADOW_MAX) else 0.0,
            contrast = if (contrast.isFinite()) contrast.clamp(CONTRAST_MIN, CONTRAST_MAX) else 1.0,
        )

    /** Colour of the field's text: the chosen colour (keeping the base transparency) or the original. */
    fun text(base: HUDColor): HUDColor {
        val chosen = color ?: return adjusted(base)
        return adjusted(chosen.copy(alpha = HUDColor.unit(base.alpha * chosen.alpha)))
    }

    /** Glow colour: follows the chosen text colour, otherwise the original glow colour. */
    fun glow(base: HUDColor): HUDColor = adjusted(color?.copy(alpha = 1.0) ?: base)

    fun glowOpacity(base: Double): Double = HUDColor.unit(base * contrast)

    /** Other colours (chart lines, markers): only the contrast applies. */
    fun accent(base: HUDColor): HUDColor = adjusted(base)

    fun adjusted(color: HUDColor): HUDColor {
        if (contrast == 1.0) return color
        fun channel(v: Double) = HUDColor.unit((v - 0.5) * contrast + 0.5)
        return HUDColor(channel(color.red), channel(color.green), channel(color.blue), color.alpha)
    }

    /** The drop shadow in reference points (opacity, radius, offsetY), or null for none. */
    val dropShadow: Triple<Double, Double, Double>?
        get() = if (shadow <= 0.001) null else Triple(0.85 * shadow, 1.5 + 4.5 * shadow, 1 + 3 * shadow)

    companion object {
        const val SHADOW_MIN = 0.0
        const val SHADOW_MAX = 1.0
        const val CONTRAST_MIN = 0.5
        const val CONTRAST_MAX = 1.5
    }
}

data class HUDItemDefinition(val id: String, val title: String)

/** Depth-mode HUD fields (1.7: each value and its label are one block). */
object DepthHUDItems {
    val all = listOf(
        HUDItemDefinition("identityGroup", "姓名、國旗與潛水種類"),
        HUDItemDefinition("depthValue", "即時深度（數值、單位與標籤）"),
        HUDItemDefinition("elapsedValue", "潛水時間（數值與標籤）"),
        HUDItemDefinition("tempValue", "水溫（數值與標籤）"),
        HUDItemDefinition("speedValue", "深度變化速度（數值與標籤）"),
        HUDItemDefinition("profileBlock", "深度曲線圖"),
        HUDItemDefinition("depthGauge", "垂直深度指示計"),
    )

    /** Items shown only while the recorded dive covers the current video time. */
    val liveIds = setOf("depthValue", "elapsedValue", "tempValue", "speedValue")

    /** Drawing (and touch) order, bottom to top: the large graphics first. */
    val drawOrder: List<HUDItemDefinition> =
        all.filter { it.id in HUDDragTuning.largeIds } + all.filter { it.id !in HUDDragTuning.largeIds }
}

/** Pool-mode HUD fields. */
object PoolHUDItems {
    val all = listOf(
        HUDItemDefinition("hudClock", "影片時間"),
        HUDItemDefinition("identityGroup", "姓名、國旗與項目"),
        HUDItemDefinition("distanceValue", "累積距離（數值、單位與標籤）"),
        HUDItemDefinition("elapsedValue", "閉氣時間（數值與標籤）"),
        HUDItemDefinition("lapValue", "目前趟次（數值與標籤）"),
        HUDItemDefinition("speedValue", "估算速率（數值與標籤）"),
        HUDItemDefinition("profileTitle", "距離／速率曲線標題"),
        HUDItemDefinition("profileBlock", "距離／速率雙曲線圖"),
        HUDItemDefinition("averageSpeed", "平均速率"),
    )

    val liveIds = setOf("hudClock", "distanceValue", "elapsedValue", "lapValue", "speedValue")

    val drawOrder: List<HUDItemDefinition> =
        all.filter { it.id in HUDDragTuning.largeIds } + all.filter { it.id !in HUDDragTuning.largeIds }
}

data class HUDCountryOption(val id: String, val title: String, val assetName: String) {
    companion object {
        /** 1.7.1: 「中華民國」 was removed (as on iOS); a saved "roc" falls back to 中華台北 in mergingDefaults. */
        val all = listOf(
            HUDCountryOption("hongkong", "香港 Hong Kong", "flag_hongkong"),
            HUDCountryOption("china", "中國 China", "flag_china"),
            HUDCountryOption("southkorea", "韓國 South Korea", "flag_southkorea"),
            HUDCountryOption("malaysia", "馬來西亞 Malaysia", "flag_malaysia"),
            HUDCountryOption("japan", "日本 Japan", "flag_japan"),
            HUDCountryOption("chinesetaipei", "中華台北 Chinese Taipei", "flag_chinesetaipei"),
        )

        fun assetName(id: String): String? = all.firstOrNull { it.id == id }?.assetName
    }
}

/** A saved HUD layout and look (將目前排版設為預設1／預設2). */
@Serializable
data class HUDLayoutPreset(
    val positions: Map<String, HUDPoint>,
    val transforms: Map<String, HUDTransform>,
    val visibility: Map<String, Boolean>? = null,
    val styles: Map<String, HUDItemStyle>? = null,
    val opacity: Double? = null,
    val fontScale: Double? = null,
    val verticalOffset: Double? = null,
    val identityScale: Double? = null,
)

/** The parts of the depth and pool HUD settings that presets save and restore. */
interface HUDLayoutSettings<T : HUDLayoutSettings<T>> {
    val positions: Map<String, HUDPoint>
    val transforms: Map<String, HUDTransform>
    val visibility: Map<String, Boolean>
    val styles: Map<String, HUDItemStyle>
    val opacity: Double
    val fontScale: Double
    val verticalOffset: Double
    val identityScale: Double
    val items: List<HUDItemDefinition>

    fun withLayout(
        positions: Map<String, HUDPoint> = this.positions,
        transforms: Map<String, HUDTransform> = this.transforms,
        visibility: Map<String, Boolean> = this.visibility,
        styles: Map<String, HUDItemStyle> = this.styles,
        opacity: Double = this.opacity,
        fontScale: Double = this.fontScale,
        verticalOffset: Double = this.verticalOffset,
        identityScale: Double = this.identityScale,
    ): T

    fun mergingDefaults(): T
    fun builtIn(): T
    fun presetKey(slot: Int): String?

    fun style(id: String): HUDItemStyle = styles[id] ?: HUDItemStyle()

    fun withStyle(style: HUDItemStyle, id: String): T {
        val next = styles.toMutableMap()
        if (style.isDefault) next.remove(id) else next[id] = style.sanitized
        return withLayout(styles = next)
    }

    fun withPosition(id: String, point: HUDPoint): T = withLayout(positions = positions + (id to point))
    fun withTransform(id: String, transform: HUDTransform): T = withLayout(transforms = transforms + (id to transform))
    fun withVisibility(id: String, visible: Boolean): T = withLayout(visibility = visibility + (id to visible))
    fun withAllVisible(visible: Boolean): T = withLayout(visibility = items.associate { it.id to visible })

    fun preset(slot: Int, store: KeyValueStore): HUDLayoutPreset? {
        val key = presetKey(slot) ?: return null
        val text = store.getString(key) ?: return null
        return runCatching { hudJson.decodeFromString<HUDLayoutPreset>(text) }.getOrNull()
    }

    fun savedPresetSlots(store: KeyValueStore): Set<Int> = setOf(1, 2).filter { preset(it, store) != null }.toSet()

    /** 「將目前排版設為預設1／2」. */
    fun savePreset(slot: Int, store: KeyValueStore) {
        val key = presetKey(slot) ?: return
        val preset = HUDLayoutPreset(positions, transforms, visibility, styles, opacity, fontScale, verticalOffset, identityScale)
        store.putString(key, hudJson.encodeToString(HUDLayoutPreset.serializer(), preset))
    }

    fun clearPreset(slot: Int, store: KeyValueStore) {
        presetKey(slot)?.let { store.remove(it) }
    }

    /** 「預設1／預設2」: applies a saved preset; null if the slot is empty. */
    fun applyingPreset(slot: Int, store: KeyValueStore): T? {
        val preset = preset(slot, store) ?: return null
        val builtIn = builtIn()
        return withLayout(
            positions = builtIn.positions + preset.positions,
            transforms = builtIn.transforms + preset.transforms,
            visibility = preset.visibility?.let { builtIn.visibility + it } ?: visibility,
            styles = preset.styles ?: styles,
            opacity = preset.opacity ?: opacity,
            fontScale = preset.fontScale ?: fontScale,
            verticalOffset = preset.verticalOffset ?: verticalOffset,
            identityScale = preset.identityScale ?: identityScale,
        ).mergingDefaults()
    }

    /** 「恢復預設位置」: positions and per-item size/rotation of preset 1, or the built-in layout. */
    fun restoringDefaultPositions(store: KeyValueStore): T {
        val builtIn = builtIn()
        val preset = preset(1, store)
        return if (preset != null) {
            withLayout(positions = builtIn.positions + preset.positions, transforms = builtIn.transforms + preset.transforms)
        } else {
            withLayout(positions = builtIn.positions, transforms = builtIn.transforms)
        }
    }
}

private fun <T> Map<String, T>.knownOnly(items: List<HUDItemDefinition>): Map<String, T> {
    val known = items.map { it.id }.toSet()
    return filterKeys { it in known }
}

@Serializable
data class HUDSettings(
    override val positions: Map<String, HUDPoint> = DEFAULT_POSITIONS,
    override val transforms: Map<String, HUDTransform> = DepthHUDItems.all.associate { it.id to HUDTransform() },
    override val visibility: Map<String, Boolean> = DepthHUDItems.all.associate { it.id to true },
    override val opacity: Double = 0.90,
    override val fontScale: Double = 0.90,
    override val verticalOffset: Double = 0.0,
    val displayName: String = "name",
    val country: String = "chinesetaipei",
    override val identityScale: Double = 0.80,
    val divingType: String = "CWTB",
    override val styles: Map<String, HUDItemStyle> = emptyMap(),
    /** 1.8: the depth gauge drawn mirrored left-right (scale on the left, badges on the right). */
    val gaugeMirrored: Boolean = false,
    /** 1.11 (iOS 1.9, V2 item 02): 「出水後隱藏所有數據」 (off for new and old settings). */
    val hidesAfterSurfacing: Boolean = false,
    /** 1.11 (iOS 1.9, V2 item 03): 「顯示 Reels 安全區」, an editing aid (off by default). */
    val showsReelsSafeArea: Boolean = false,
) : HUDLayoutSettings<HUDSettings> {
    override val items: List<HUDItemDefinition> get() = DepthHUDItems.all

    override fun withLayout(
        positions: Map<String, HUDPoint>, transforms: Map<String, HUDTransform>, visibility: Map<String, Boolean>,
        styles: Map<String, HUDItemStyle>, opacity: Double, fontScale: Double, verticalOffset: Double, identityScale: Double,
    ) = copy(
        positions = positions, transforms = transforms, visibility = visibility, styles = styles, opacity = opacity,
        fontScale = fontScale, verticalOffset = verticalOffset, identityScale = identityScale,
    )

    override fun builtIn() = HUDSettings()
    override fun presetKey(slot: Int): String? = PRESET_KEYS[slot]

    override fun mergingDefaults(): HUDSettings {
        val defaults = HUDSettings()
        val items = DepthHUDItems.all
        val p = positions.knownOnly(items).toMutableMap()
        val t = transforms.knownOnly(items).toMutableMap()
        val v = visibility.knownOnly(items).toMutableMap()
        for (item in items) {
            if (p[item.id] == null) defaults.positions[item.id]?.let { p[item.id] = it }
            if (t[item.id] == null) t[item.id] = HUDTransform()
            if (v[item.id] == null) v[item.id] = defaults.visibility[item.id] ?: true
        }
        return copy(
            positions = p, transforms = t.withChartBox("profileBlock"), visibility = v,
            opacity = opacity.clamp(0.2, 1.0),
            fontScale = fontScale.clamp(0.7, 1.4),
            verticalOffset = verticalOffset.clamp(-15.0, 25.0),
            identityScale = identityScale.clamp(0.6, 1.8),
            displayName = displayName.take(30),
            divingType = if (divingType in DIVE_TYPES) divingType else "CWTB",
            country = if (HUDCountryOption.assetName(country) != null) country else "chinesetaipei",
            styles = styles.knownOnly(items).mapValues { it.value.sanitized }.filterValues { !it.isDefault },
        )
    }

    fun save(store: KeyValueStore) = store.putString(STORAGE_KEY, hudJson.encodeToString(serializer(), this))

    companion object {
        const val STORAGE_KEY = "depthstudio.native.hud-settings.v1"
        val DIVE_TYPES = listOf("CWTB", "CNF", "CWT", "FIM", "VWT", "DPV")
        val PRESET_KEYS = mapOf(1 to "depthstudio.native.hud-default-layout.v1", 2 to "depthstudio.native.hud-layout-preset2.v1")
        val DEFAULT_POSITIONS = mapOf(
            "identityGroup" to HUDPoint(25.0, 76.0),
            "depthValue" to HUDPoint(20.0, 18.0),
            "elapsedValue" to HUDPoint(55.0, 18.0),
            "tempValue" to HUDPoint(82.0, 18.0),
            "speedValue" to HUDPoint(82.0, 74.0),
            "profileBlock" to HUDPoint(50.0, 89.0),
            "depthGauge" to HUDPoint(86.0, 46.0),
        )

        fun decode(text: String): HUDSettings? = runCatching { hudJson.decodeFromString(serializer(), text) }.getOrNull()

        fun load(store: KeyValueStore): HUDSettings =
            store.getString(STORAGE_KEY)?.let { decode(it) }?.mergingDefaults() ?: HUDSettings()

        fun originalColor(id: String): HUDColor = HUDColor.WHITE
    }
}

@Serializable
data class PoolHUDSettings(
    override val positions: Map<String, HUDPoint> = DEFAULT_POSITIONS,
    override val transforms: Map<String, HUDTransform> = PoolHUDItems.all.associate { it.id to HUDTransform() },
    override val visibility: Map<String, Boolean> = DEFAULT_VISIBILITY,
    override val opacity: Double = 0.90,
    override val fontScale: Double = 0.90,
    override val verticalOffset: Double = 0.0,
    val displayName: String = "name",
    val country: String = "chinesetaipei",
    override val identityScale: Double = 0.80,
    val discipline: String = "DYNB",
    override val styles: Map<String, HUDItemStyle> = emptyMap(),
    /** 1.11 (iOS 1.9, V2 item 03): 「顯示 Reels 安全區」, an editing aid (off by default). */
    val showsReelsSafeArea: Boolean = false,
) : HUDLayoutSettings<PoolHUDSettings> {
    override val items: List<HUDItemDefinition> get() = PoolHUDItems.all

    override fun withLayout(
        positions: Map<String, HUDPoint>, transforms: Map<String, HUDTransform>, visibility: Map<String, Boolean>,
        styles: Map<String, HUDItemStyle>, opacity: Double, fontScale: Double, verticalOffset: Double, identityScale: Double,
    ) = copy(
        positions = positions, transforms = transforms, visibility = visibility, styles = styles, opacity = opacity,
        fontScale = fontScale, verticalOffset = verticalOffset, identityScale = identityScale,
    )

    override fun builtIn() = PoolHUDSettings()
    override fun presetKey(slot: Int): String? = PRESET_KEYS[slot]

    override fun mergingDefaults(): PoolHUDSettings {
        val defaults = PoolHUDSettings()
        val items = PoolHUDItems.all
        val p = positions.knownOnly(items).toMutableMap()
        val t = transforms.knownOnly(items).toMutableMap()
        val v = visibility.knownOnly(items).toMutableMap()
        for (item in items) {
            if (p[item.id] == null) defaults.positions[item.id]?.let { p[item.id] = it }
            if (t[item.id] == null) t[item.id] = HUDTransform()
            if (v[item.id] == null) v[item.id] = defaults.visibility[item.id] ?: true
        }
        return copy(
            positions = p, transforms = t.withChartBox(null), visibility = v,
            opacity = opacity.clamp(0.2, 1.0),
            fontScale = fontScale.clamp(0.7, 1.4),
            verticalOffset = verticalOffset.clamp(-15.0, 25.0),
            identityScale = identityScale.clamp(0.6, 1.8),
            displayName = displayName.take(30),
            discipline = if (discipline in DISCIPLINES) discipline else "DYNB",
            country = if (HUDCountryOption.assetName(country) != null) country else "chinesetaipei",
            styles = styles.knownOnly(items).mapValues { it.value.sanitized }.filterValues { !it.isDefault },
        )
    }

    fun save(store: KeyValueStore) = store.putString(STORAGE_KEY, hudJson.encodeToString(serializer(), this))

    companion object {
        const val STORAGE_KEY = "depthstudio.native.pool-hud-settings.v1"
        val DISCIPLINES = listOf("DYN", "DYNB", "DNF")
        val PRESET_KEYS = mapOf(1 to "depthstudio.native.pool-hud-default-layout.v1", 2 to "depthstudio.native.pool-hud-layout-preset2.v1")
        val DEFAULT_POSITIONS = mapOf(
            "hudClock" to HUDPoint(88.0, 3.0),
            "identityGroup" to HUDPoint(27.0, 76.0),
            "distanceValue" to HUDPoint(24.0, 18.0),
            "elapsedValue" to HUDPoint(62.0, 18.0),
            "lapValue" to HUDPoint(85.0, 18.0),
            "speedValue" to HUDPoint(82.0, 68.5),
            "profileTitle" to HUDPoint(30.0, 82.0),
            "profileBlock" to HUDPoint(50.0, 89.0),
            "averageSpeed" to HUDPoint(82.0, 60.0),
        )
        val DEFAULT_VISIBILITY = mapOf(
            "hudClock" to false, "identityGroup" to true, "distanceValue" to true, "elapsedValue" to true,
            "lapValue" to true, "speedValue" to true, "profileTitle" to false, "profileBlock" to true,
            "averageSpeed" to false,
        )

        fun decode(text: String): PoolHUDSettings? = runCatching { hudJson.decodeFromString(serializer(), text) }.getOrNull()

        /** On first use the athlete name and flag are taken from the depth-mode settings. */
        fun load(store: KeyValueStore): PoolHUDSettings {
            store.getString(STORAGE_KEY)?.let { decode(it) }?.let { return it.mergingDefaults() }
            val depth = HUDSettings.load(store)
            return PoolHUDSettings(displayName = depth.displayName, country = depth.country, identityScale = depth.identityScale)
                .mergingDefaults()
        }

        fun originalColor(id: String): HUDColor = when (id) {
            "profileTitle", "averageSpeed" -> HUDColor.MUTED
            else -> HUDColor.WHITE
        }
    }
}

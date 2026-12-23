package com.starrimpet.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/**
 * 输入框在全屏 Overlay 坐标系下的精确几何边界（像素 px）
 */
@Stable
data class InputRimGeometry(
    val canvasWidth: Float,
    val canvasHeight: Float,
    val cardLeft: Float,
    val cardRight: Float,
    val inputTop: Float,
    val inputBottom: Float,
    val cornerRadiusPx: Float,
    val density: Float
) {
    /** 平直顶边左端点（跳过大圆角输入框弧段，雪球一过此处立刻顺坡滑落绝不卡住） */
    val inputLeft: Float get() = cardLeft + cornerRadiusPx * 0.68f
    /** 平直顶边右端点 */
    val inputRight: Float get() = cardRight - cornerRadiusPx * 0.68f
    val span: Float get() = max(40f, inputRight - inputLeft)
    val valid: Boolean get() = canvasWidth > 40f && inputTop > 12f && span > 40f
}

/**
 * Star Rim Pet ✦ 局域飘雪 + 自找平实时积雪高度场（可与 3D QQ 糖桌宠物理共享）
 */
@Stable
class SeasonalSnowFieldState {
    companion object {
        const val DRIFT_BINS = 76
        const val SNOW_PLATEAU_DP = 7.8f
        const val DESIRED_FLAKES = 24
    }

    val snowBins = FloatArray(DRIFT_BINS) // 单位：dp（与屏幕密度无关，绘制时乘 density）
    private val snowBinsTmp = FloatArray(DRIFT_BINS)
    val snowRipple = FloatArray(DRIFT_BINS)
    private val snowRippleVel = FloatArray(DRIFT_BINS)

    data class SnowFlake(
        var x: Float,
        var y: Float,
        var rDp: Float,
        var vyDpPerSec: Float,
        var vxDpPerSec: Float,
        var hopVyDp: Float = 0f,
        var hopVxDp: Float = 0f,
        var phase: Float,
        var alpha: Float,
        var isCrystal: Boolean,
        var isGoldDust: Boolean = false
    )

    data class HoppingFlake(
        var x: Float,
        var y: Float,
        var baseY: Float,
        var vxDp: Float,
        var vyDp: Float,
        var gravityDp: Float,
        var rDp: Float,
        var alpha: Float,
        var life: Float,
        var decay: Float,
        var isCrystal: Boolean,
        var bouncedOnce: Boolean = false
    )

    data class ClumpLobe(val dxDp: Float, val dyDp: Float, val rDp: Float)

    data class FallingClump(
        var x: Float,
        var y: Float,
        var vxDp: Float,
        var vyDp: Float,
        var rotDeg: Float,
        var vrotDeg: Float,
        var scale: Float,
        var alpha: Float,
        var baseRDp: Float,
        val lobes: List<ClumpLobe>,
        var age: Float = 0f
    )

    val flakes = ArrayList<SnowFlake>(32)
    val hoppingFlakes = ArrayList<HoppingFlake>(20)
    val fallingClumps = ArrayList<FallingClump>(8)

    private var clumpCooldown = 4.5f
    private var lastClumpZone = -1
    private var spawnZoneCursor = 0
    private var relaxFrameCounter = 0
    private var lastBounceNs = 0L
    private var lastInputTop = Float.NaN
    /** 圣诞香槟金串灯弹簧轻晃状态（打字时轻晃一下） */
    private var stringLightSwing = 0f
    private var stringLightVel = 0f
    var stateTime: Float = 0f
        private set

    init {
        resetSnowField(initialWhisper = true)
    }

    fun resetSnowField(initialWhisper: Boolean = false) {
        snowBins.fill(0f)
        snowRipple.fill(0f)
        snowRippleVel.fill(0f)
        fallingClumps.clear()
        hoppingFlakes.clear()
        clumpCooldown = 4.2f
        lastClumpZone = -1
        if (initialWhisper) {
            for (k in 0 until 6) {
                val normX = (k + 0.25f + Random.nextFloat() * 0.5f) / 6f
                depositSnowAtNormX(normX, 0.44f + Random.nextFloat() * 0.28f)
            }
            relaxSnowBins(1)
        }
    }

    private fun edgeTaperFactor(normX: Float): Float {
        if (normX < 0.06f) return sin((normX / 0.06f) * (PI.toFloat() / 2f))
        if (normX > 0.94f) return sin(((1f - normX) / 0.06f) * (PI.toFloat() / 2f))
        return 1f
    }

    fun relaxSnowBins(passes: Int = 1) {
        repeat(passes) {
            snowBins.copyInto(snowBinsTmp)
            for (i in 0 until DRIFT_BINS - 1) {
                val avgH = (snowBins[i] + snowBins[i + 1]) * 0.5f
                val fullness = min(1f, avgH / SNOW_PLATEAU_DP)
                val maxSlope = 0.55f - fullness * 0.40f
                val diff = snowBins[i] - snowBins[i + 1]
                if (abs(diff) > maxSlope) {
                    val move = (diff - sign(diff) * maxSlope) * (0.24f + fullness * 0.20f)
                    snowBinsTmp[i] -= move
                    snowBinsTmp[i + 1] += move
                }
            }
            for (i in 1 until DRIFT_BINS - 1) {
                val t = i.toFloat() / (DRIFT_BINS - 1)
                val cap = (SNOW_PLATEAU_DP + 1.8f) * edgeTaperFactor(t)
                snowBins[i] = min(
                    cap,
                    snowBinsTmp[i - 1] * 0.13f + snowBinsTmp[i] * 0.74f + snowBinsTmp[i + 1] * 0.13f
                )
            }
            snowBins[0] *= 0.22f
            snowBins[1] *= 0.58f
            snowBins[DRIFT_BINS - 2] *= 0.58f
            snowBins[DRIFT_BINS - 1] *= 0.22f
        }
    }

    fun depositSnowAtNormX(normX: Float, amountDp: Float) {
        val clamped = normX.coerceIn(0.01f, 0.99f)
        val center = (clamped * (DRIFT_BINS - 1)).roundToInt()
        val localH = snowBins[center]
        val fullness = min(1f, localH / SNOW_PLATEAU_DP)
        val spreadSigma = 4.8f + fullness * 14.0f
        val radius = (4f + fullness * 7f).roundToInt()
        for (d in -radius..radius) {
            val idx = center + d
            if (idx < 1 || idx >= DRIFT_BINS - 1) continue
            val t = idx.toFloat() / (DRIFT_BINS - 1)
            val w = exp(-(d * d).toFloat() / spreadSigma)
            val neighborFull = min(1f, snowBins[idx] / SNOW_PLATEAU_DP)
            val gain = amountDp * w * (0.44f - neighborFull * 0.26f)
            val cap = (SNOW_PLATEAU_DP + 1.8f) * edgeTaperFactor(t)
            snowBins[idx] = min(cap, snowBins[idx] + max(0f, gain))
        }
    }

    fun totalSnow(): Float {
        var s = 0f
        for (i in 0 until DRIFT_BINS) s += snowBins[i]
        return s
    }

    fun maxSnowDp(): Float {
        var m = 0f
        for (i in 0 until DRIFT_BINS) {
            val h = snowBins[i] + max(0f, snowRipple[i])
            if (h > m) m = h
        }
        return m
    }

    fun ensureRimSnow() {
        if (totalSnow() < 45f) {
            for (k in 0 until 14) {
                depositSnowAtNormX(0.08f + (k / 14f) * 0.84f, 1.15f)
            }
            relaxSnowBins(2)
        }
    }

    fun getDriftHeightDpAtNormX(normX: Float): Float {
        val clamped = normX.coerceIn(0f, 1f)
        val f = clamped * (DRIFT_BINS - 1)
        val i0 = f.toInt().coerceIn(0, DRIFT_BINS - 1)
        val i1 = min(DRIFT_BINS - 1, i0 + 1)
        val frac = f - i0
        val baseH = snowBins[i0] * (1f - frac) + snowBins[i1] * frac
        val rip = snowRipple[i0] * (1f - frac) + snowRipple[i1] * frac
        return max(0f, baseH + if (baseH > 0.6f) rip else 0f)
    }

    fun getDriftHeightPxAtX(xPx: Float, rim: InputRimGeometry): Float {
        return getDriftHeightDpAtNormX((xPx - rim.inputLeft) / rim.span) * rim.density
    }

    fun consumeSnowNear(xPx: Float, amountDp: Float, rim: InputRimGeometry) {
        val nX = (xPx - rim.inputLeft) / rim.span
        if (nX < 0.03f || nX > 0.97f) return
        val c = (nX * (DRIFT_BINS - 1)).roundToInt()
        for (d in -3..3) {
            val i = c + d
            if (i < 1 || i >= DRIFT_BINS - 1) continue
            val take = min(max(0f, snowBins[i] - 0.4f), amountDp * exp(-(d * d).toFloat() / 4f) * 0.35f)
            snowBins[i] -= take
        }
    }

    fun pressFootprintAt(xPx: Float, rim: InputRimGeometry) {
        val nX = ((xPx - rim.inputLeft) / rim.span).coerceIn(0f, 1f)
        val c = (nX * (DRIFT_BINS - 1)).roundToInt()
        for (d in -1..1) {
            val i = c + d
            if (i < 1 || i >= DRIFT_BINS - 1 || snowBins[i] <= 1.1f) continue
            val press = min(0.03f, (snowBins[i] - 1.1f) * 0.02f)
            snowBins[i] -= press
            if (i - 2 >= 1) snowBins[i - 2] += press * 0.4f
            if (i + 2 < DRIFT_BINS - 1) snowBins[i + 2] += press * 0.4f
        }
    }

    private fun pickBalancedFlakeNormX(): Float {
        val zone = spawnZoneCursor % 4
        spawnZoneCursor++
        return (zone + 0.06f + Random.nextFloat() * 0.88f) / 4f
    }

    private fun pickRandomClumpBin(minHeightDp: Float = 5.4f): Int {
        val ranges = arrayOf(
            4..(DRIFT_BINS * 0.34f).toInt(),
            (DRIFT_BINS * 0.34f).toInt()..(DRIFT_BINS * 0.66f).toInt(),
            (DRIFT_BINS * 0.66f).toInt()..(DRIFT_BINS - 5)
        )
        val eligible = ArrayList<Pair<Int, List<Int>>>(3)
        for (z in 0..2) {
            val bins = ranges[z].filter { snowBins[it] >= minHeightDp }
            if (bins.isNotEmpty()) eligible.add(z to bins)
        }
        if (eligible.isEmpty()) return -1
        val fresh = eligible.filter { it.first != lastClumpZone }
        val pool = if (fresh.isNotEmpty()) fresh else eligible
        val chosen = pool[Random.nextInt(pool.size)]
        lastClumpZone = chosen.first
        return chosen.second[Random.nextInt(chosen.second.size)]
    }

    private fun spawnSnowClumpAt(binIdx: Int, rim: InputRimGeometry) {
        val d = rim.density
        val normX = binIdx.toFloat() / (DRIFT_BINS - 1)
        val x = rim.inputLeft + rim.span * normX
        val hHerePx = snowBins[binIdx] * d
        for (k in -5..5) {
            val idx = binIdx + k
            if (idx < 1 || idx >= DRIFT_BINS - 1) continue
            snowBins[idx] = max(0f, snowBins[idx] - 2.3f * exp(-(k * k).toFloat() / 9.5f))
        }
        val baseRDp = 3.1f + Random.nextFloat() * 2.0f
        val lobeCount = 3 + Random.nextInt(3)
        val lobes = List(lobeCount) { k ->
            val a = (k.toFloat() / lobeCount) * (PI.toFloat() * 2f) + Random.nextFloat() * 0.6f
            val dist = baseRDp * (0.42f + Random.nextFloat() * 0.35f)
            ClumpLobe(cos(a) * dist, sin(a) * dist, baseRDp * (0.50f + Random.nextFloat() * 0.28f))
        }
        fallingClumps.add(
            FallingClump(
                x = x,
                y = rim.inputTop - max(1f * d, hHerePx * 0.45f),
                vxDp = (Random.nextFloat() - 0.5f) * 8f,
                vyDp = 12f + Random.nextFloat() * 8f,
                rotDeg = Random.nextFloat() * 360f,
                vrotDeg = (Random.nextFloat() - 0.5f) * 32f,
                scale = 1f,
                alpha = 0.92f,
                baseRDp = baseRDp,
                lobes = lobes
            )
        )
        clumpCooldown = 7.5f + Random.nextFloat() * 5.0f
    }

    /**
     * 打字触发克制、低幅、均匀不重复的小雪粒轻蹦（绝不爆泡沫渣！）
     */
    fun triggerKeystrokeBounce(rim: InputRimGeometry, intensity: Float = 1f) {
        if (!rim.valid) return
        val nowNs = System.nanoTime()
        if (nowNs - lastBounceNs < 45_000_000L) return
        lastBounceNs = nowNs

        val d = rim.density
        val segments = 3 + Random.nextInt(3) // 3..5 均匀分区
        for (s in 0 until segments) {
            val normX = (s + 0.16f + Random.nextFloat() * 0.68f) / segments
            val x = rim.inputLeft + normX * rim.span
            val hHereDp = getDriftHeightDpAtNormX(normX)
            val y = rim.inputTop - max(0.5f, hHereDp * (0.65f + Random.nextFloat() * 0.35f)) * d
            hoppingFlakes.add(
                HoppingFlake(
                    x = x,
                    y = y,
                    baseY = rim.inputTop - max(0f, hHereDp * 0.6f) * d,
                    vxDp = (Random.nextFloat() - 0.5f) * 16f,
                    vyDp = -(28f + Random.nextFloat() * 28f) * intensity,
                    gravityDp = 140f + Random.nextFloat() * 55f,
                    rDp = 0.9f + Random.nextFloat() * 1.15f,
                    alpha = 0.38f + Random.nextFloat() * 0.34f,
                    life = 1f,
                    decay = 0.95f + Random.nextFloat() * 0.55f,
                    isCrystal = Random.nextFloat() > 0.84f
                )
            )
        }
        while (hoppingFlakes.size > 16) hoppingFlakes.removeAt(0)

        // 表面微微弹性涟漪
        val ripCount = 2 + Random.nextInt(2)
        for (k in 0 until ripCount) {
            val center = 3 + Random.nextInt(DRIFT_BINS - 6)
            val amp = (0.35f + Random.nextFloat() * 0.45f) * intensity
            for (dd in -3..3) {
                val idx = center + dd
                if (idx in 1 until DRIFT_BINS - 1 && snowBins[idx] > 0.4f) {
                    snowRippleVel[idx] += amp * exp(-(dd * dd).toFloat() / 3.5f) * 0.42f
                }
            }
        }

        // 打字时温柔轻拨一下圣诞香槟金串灯
        stringLightVel += (Random.nextFloat() - 0.5f) * 2.4f * intensity + 0.9f * intensity
        stringLightVel = stringLightVel.coerceIn(-4.5f, 4.5f)

        // 打字震动偶尔松动一块随机分区的厚雪团
        if (clumpCooldown <= 0f && Random.nextFloat() < 0.14f) {
            val idx = pickRandomClumpBin(5.2f)
            if (idx >= 0) spawnSnowClumpAt(idx, rim)
        }
    }

    /**
     * 每帧推进飘雪与实时积雪，支持与小四角星物理接雪回调
     */
    fun step(
        dt: Float,
        rim: InputRimGeometry,
        bandHeightDp: Float,
        petCatchFlake: ((xPx: Float, yPx: Float) -> Boolean)? = null
    ) {
        if (!rim.valid) return
        stateTime += dt
        clumpCooldown = max(0f, clumpCooldown - dt)

        val d = rim.density
        val bandPx = bandHeightDp * d
        val bandTop = rim.inputTop - bandPx

        // 键盘顶起 / 收起或输入框增高时，让所有飘雪、轻蹦雪粒与掉落雪团紧贴新顶边同步平移
        if (!lastInputTop.isNaN()) {
            val dy = rim.inputTop - lastInputTop
            if (abs(dy) > 0.5f) {
                for (i in flakes.indices) flakes[i].y += dy
                for (i in hoppingFlakes.indices) {
                    hoppingFlakes[i].y += dy
                    hoppingFlakes[i].baseY += dy
                }
                for (i in fallingClumps.indices) fallingClumps[i].y += dy
            }
        }
        lastInputTop = rim.inputTop

        while (flakes.size < DESIRED_FLAKES) {
            val norm = pickBalancedFlakeNormX()
            flakes.add(
                SnowFlake(
                    x = rim.inputLeft + norm * rim.span,
                    y = bandTop + Random.nextFloat() * bandPx,
                    rDp = 0.9f + Random.nextFloat() * 1.4f,
                    vyDpPerSec = 6.8f + Random.nextFloat() * 9.5f, // 舒缓 0.5× 冬日慢飘雪
                    vxDpPerSec = (Random.nextFloat() - 0.5f) * 3.6f,
                    phase = (flakes.size.toFloat() / DESIRED_FLAKES) * (PI.toFloat() * 2f) + Random.nextFloat() * 0.4f,
                    alpha = 0.36f + Random.nextFloat() * 0.42f,
                    isCrystal = Random.nextFloat() > 0.82f,
                    isGoldDust = Random.nextFloat() < 0.11f
                )
            )
        }

        for (i in flakes.indices) {
            val f = flakes[i]
            f.hopVyDp *= 0.91f
            f.hopVxDp *= 0.92f
            f.y += (f.vyDpPerSec + f.hopVyDp) * dt * d
            f.x += (f.vxDpPerSec + f.hopVxDp + sin(stateTime * 0.65f + f.phase) * 4.8f) * dt * d

            if (f.x < rim.inputLeft - 6f * d) f.x = rim.inputRight + 4f * d
            if (f.x > rim.inputRight + 6f * d) f.x = rim.inputLeft - 4f * d
            if (f.y < bandTop - 16f * d || f.y > rim.inputTop + 12f * d) {
                f.y = bandTop + Random.nextFloat() * bandPx
                f.x = rim.inputLeft + pickBalancedFlakeNormX() * rim.span
            }

            val normX = (f.x - rim.inputLeft) / rim.span
            val surfaceY = rim.inputTop - getDriftHeightDpAtNormX(normX) * d

            if (petCatchFlake != null && petCatchFlake(f.x, f.y)) {
                f.y = bandTop + Random.nextFloat() * 6f * d
                f.x = rim.inputLeft + pickBalancedFlakeNormX() * rim.span
                continue
            }

            if (f.y >= surfaceY + 0.5f * d) {
                if (normX in 0f..1f) {
                    depositSnowAtNormX(normX, 0.19f + f.rDp * 0.105f)
                    if (clumpCooldown <= 0f && Random.nextFloat() < 0.06f) {
                        val dropIdx = pickRandomClumpBin(5.6f)
                        if (dropIdx >= 0) spawnSnowClumpAt(dropIdx, rim)
                    }
                }
                f.y = bandTop + Random.nextFloat() * 6f * d
                f.x = rim.inputLeft + pickBalancedFlakeNormX() * rim.span
                f.hopVyDp = 0f
                f.hopVxDp = 0f
            }
        }

        relaxFrameCounter++
        if (relaxFrameCounter % 4 == 0) relaxSnowBins(1)

        for (i in 0 until DRIFT_BINS) {
            snowRippleVel[i] += -snowRipple[i] * 0.24f
            snowRippleVel[i] *= 0.78f
            snowRipple[i] = (snowRipple[i] + snowRippleVel[i]).coerceIn(-0.8f, 2.2f)
        }
        // 推进圣诞小串灯的柔和微晃阻尼弹簧
        val lightAcc = -22f * stringLightSwing - 3.8f * stringLightVel
        stringLightVel += lightAcc * dt
        stringLightSwing = (stringLightSwing + stringLightVel * dt).coerceIn(-1.2f, 1.2f)

        // 更新轻蹦小雪粒
        for (i in hoppingFlakes.lastIndex downTo 0) {
            val hf = hoppingFlakes[i]
            hf.vyDp += hf.gravityDp * dt
            hf.x += hf.vxDp * dt * d
            hf.y += hf.vyDp * dt * d
            if (hf.y >= hf.baseY && hf.vyDp > 0f) {
                if (!hf.bouncedOnce && hf.vyDp > 26f) {
                    hf.y = hf.baseY
                    hf.vyDp = -hf.vyDp * 0.28f
                    hf.vxDp *= 0.6f
                    hf.bouncedOnce = true
                } else {
                    hf.y = hf.baseY
                    hf.vyDp = 0f
                    hf.life -= dt * 3.5f
                }
            }
            hf.life -= hf.decay * dt
            if (hf.life <= 0f) hoppingFlakes.removeAt(i)
        }

        // 更新滑落雪团（真实小重力加速）
        for (i in fallingClumps.lastIndex downTo 0) {
            val c = fallingClumps[i]
            c.age += dt
            if (c.age < 0.22f) {
                c.vyDp += 55f * dt
            } else {
                c.vyDp = min(142f, c.vyDp + 215f * dt)
            }
            c.x += c.vxDp * dt * d
            c.y += c.vyDp * dt * d
            c.rotDeg += c.vrotDeg * dt
            val pastBottom = c.y - (rim.inputBottom - 12f * d)
            if (pastBottom > 0f) {
                c.alpha -= dt * 2.2f
                c.scale = max(0.25f, c.scale - dt * 0.95f)
            } else if (c.y > rim.inputTop + 14f * d) {
                c.alpha = min(c.alpha, 0.74f)
            }
            if (c.alpha <= 0.02f || c.y > rim.canvasHeight + 16f * d) {
                fallingClumps.removeAt(i)
            }
        }
    }

    fun resolveSnowColors(isDark: Boolean, customHex: String?): Triple<Color, Color, Color> {
        val p = resolveSnowPalette(isDark, customHex)
        return Triple(p.flake, p.bright, p.mid)
    }

    /**
     * 绘制后景雪花 + 轻蹦雪粒 + 实时积雪毯 + 掉落雪团
     */
    fun drawSnowBackLayer(
        scope: DrawScope,
        rim: InputRimGeometry,
        isDark: Boolean,
        bandHeightDp: Float,
        opacityScale: Float,
        customHex: String?,
        christmasEnabled: Boolean = false
    ) {
        if (!rim.valid) return
        val d = rim.density
        val bandPx = bandHeightDp * d
        val bandTop = rim.inputTop - bandPx

        // 键盘顶起 / 收起或输入框增高时，让所有飘雪、轻蹦雪粒与掉落雪团紧贴新顶边同步平移
        if (!lastInputTop.isNaN()) {
            val dy = rim.inputTop - lastInputTop
            if (abs(dy) > 0.5f) {
                for (i in flakes.indices) flakes[i].y += dy
                for (i in hoppingFlakes.indices) {
                    hoppingFlakes[i].y += dy
                    hoppingFlakes[i].baseY += dy
                }
                for (i in fallingClumps.indices) fallingClumps[i].y += dy
            }
        }
        lastInputTop = rim.inputTop
        val palette = resolveSnowPalette(isDark, customHex)
        val flakeColor = palette.flake
        val topColor = palette.bright
        val midColor = palette.mid

        // 1. 局域带飘雪（顶部 36% 柔和渐入；圣诞模式偶尔掺入 ~11% 清透淡鹅黄星光微粒，绝不暗沉！）
        val starlightCore = if (isDark) Color(0xFFFFF5C2) else Color(0xFFFFEC9E)
        val starlightGlow = if (isDark) Color(0xFFFFE58A) else Color(0xFFFFE17D)
        for (i in flakes.indices) {
            val f = flakes[i]
            val normX = (f.x - rim.inputLeft) / rim.span
            val relY = (f.y - bandTop) / max(1f, bandPx)
            val topFade = (relY / 0.36f).coerceIn(0f, 1f)
            val sideFade = (1f - max(0f, abs(normX - 0.5f) - 0.45f) * 6f).coerceIn(0f, 1f)
            val drawAlpha = (f.alpha * opacityScale * topFade * sideFade).coerceIn(0f, 1f)
            if (christmasEnabled && f.isGoldDust) {
                val twinkle = 0.65f + 0.35f * sin(stateTime * 2.8f + f.phase * 2f)
                val ga = (drawAlpha * 1.10f * twinkle).coerceIn(0f, 0.88f)
                if (ga > 0.02f) {
                    val glowR = f.rDp * d * 3.1f
                    scope.drawCircle(
                        brush = Brush.radialGradient(
                            listOf(starlightGlow.copy(alpha = ga * 0.48f), Color.Transparent),
                            center = Offset(f.x, f.y),
                            radius = max(1f, glowR)
                        ),
                        radius = glowR,
                        center = Offset(f.x, f.y)
                    )
                    // 极清透的淡鹅黄微光星点
                    drawSnowParticle(scope, f.x, f.y, f.rDp * d * 0.90f, true, starlightCore, ga)
                }
            } else {
                drawSnowParticle(scope, f.x, f.y, f.rDp * d, f.isCrystal, flakeColor, drawAlpha)
            }
        }

        // 2. 打字轻蹦小雪粒
        for (i in hoppingFlakes.indices) {
            val hf = hoppingFlakes[i]
            val a = (hf.alpha * min(0.95f, opacityScale * 1.15f) * min(1f, hf.life * 1.25f)).coerceIn(0f, 1f)
            drawSnowParticle(scope, hf.x, hf.y, hf.rDp * d, hf.isCrystal, flakeColor, a)
        }

        // 3. 实时自找平连续积雪毯
        drawDriftBlanket(scope, rim, topColor, midColor, opacityScale, heightRatio = 1.0f, overhang = true)

        // 4. 随机分区小重力掉雪团
        val clumpAlphaScale = min(1f, 0.45f + opacityScale * 0.65f)
        for (i in fallingClumps.indices) {
            val c = fallingClumps[i]
            val a = (c.alpha * clumpAlphaScale).coerceIn(0f, 1f)
            if (a <= 0.01f) continue
            val br = c.baseRDp * d
            scope.withTransform({
                translate(c.x, c.y)
                rotate(c.rotDeg, Offset.Zero)
                scale(c.scale, c.scale, Offset.Zero)
            }) {
                val brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to topColor.copy(alpha = a),
                        0.75f to midColor.copy(alpha = a * 0.94f),
                        1f to midColor.copy(alpha = a * 0.25f)
                    ),
                    center = Offset(-br * 0.3f, -br * 0.3f),
                    radius = br * 1.55f
                )
                drawCircle(brush = brush, radius = br * 0.88f, center = Offset.Zero)
                for (lb in c.lobes) {
                    drawCircle(
                        brush = brush,
                        radius = lb.rDp * d,
                        center = Offset(lb.dxDp * d, lb.dyDp * d)
                    )
                }
            }
        }
    }

    /**
     * 圣诞限定：挂在输入框顶框屋檐的香槟金微光小串灯（细暗金铜丝 + 焦外呼吸柔光珠，打字时轻晃！）
     */
    fun drawChristmasFairyLights(
        scope: DrawScope,
        rim: InputRimGeometry,
        isDark: Boolean,
        timeSec: Float = stateTime
    ) {
        if (!rim.valid) return
        val d = rim.density
        val xStart = rim.inputLeft + 4f * d
        val xEnd = rim.inputRight - 4f * d
        val totalSpan = xEnd - xStart
        if (totalSpan < 60f * d) return

        val segs = 3
        val segW = totalSpan / segs
        val baseY = rim.inputTop + 0.8f * d
        val wireColor = if (isDark) Color(0xFFD8B87E).copy(alpha = 0.40f) else Color(0xFFB5925E).copy(alpha = 0.38f)
        val swingDx = stringLightSwing * 2.2f * d
        val swingDy = abs(stringLightSwing) * 1.1f * d

        // 1. 3 段纤细暗金铜丝柔弧
        val wirePath = Path().apply {
            moveTo(xStart, baseY)
            for (s in 0 until segs) {
                val sx = xStart + s * segW
                val ex = sx + segW
                val sag = (if (s == 1) 6.6f else 5.4f) * d + swingDy
                val cx = (sx + ex) * 0.5f + swingDx * (if (s % 2 == 0) 1f else -0.8f)
                quadraticTo(cx, baseY + sag, ex, baseY)
            }
        }
        scope.drawPath(wirePath, color = wireColor, style = Stroke(width = 0.82f * d, cap = StrokeCap.Round))

        // 2. 沿铜丝柔和垂挂 10 颗香槟金 / 奶霜白呼吸微光灯珠（绝不刺眼，拒绝土味红绿跑马灯）
        val bulbsPerSeg = intArrayOf(3, 4, 3)
        var idx = 0
        for (s in 0 until segs) {
            val sx = xStart + s * segW
            val ex = sx + segW
            val sag = (if (s == 1) 6.6f else 5.4f) * d + swingDy
            val cx = (sx + ex) * 0.5f + swingDx * (if (s % 2 == 0) 1f else -0.8f)
            val count = bulbsPerSeg[s]
            for (k in 0 until count) {
                val u = (k + 0.5f) / count
                val omt = 1f - u
                val bx = omt * omt * sx + 2f * omt * u * cx + u * u * ex
                val by = omt * omt * baseY + 2f * omt * u * (baseY + sag) + u * u * baseY + 1.2f * d
                val phase = idx * 1.37f
                val pulse = 0.62f + 0.38f * (0.5f + 0.5f * sin(timeSec * 1.85f + phase))
                val isCream = idx % 3 == 1
                val haloCol = if (isCream) Color(0xFFFFF1CE) else Color(0xFFFFCF7A)
                val coreCol = if (isCream) Color(0xFFFFFCF2) else Color(0xFFFFE5A8)
                val haloR = (if (isDark) 7.4f else 6.0f) * d * (0.88f + 0.18f * pulse)
                val bulbR = 1.55f * d
                // 极柔失焦光晕 bokeh
                scope.drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to haloCol.copy(alpha = (if (isDark) 0.56f else 0.42f) * pulse),
                            0.45f to haloCol.copy(alpha = (if (isDark) 0.22f else 0.16f) * pulse),
                            1f to Color.Transparent
                        ),
                        center = Offset(bx, by),
                        radius = max(1f, haloR)
                    ),
                    radius = haloR,
                    center = Offset(bx, by)
                )
                // 小铜灯座点 + 暖白灯珠核心
                scope.drawCircle(color = wireColor, radius = 0.75f * d, center = Offset(bx, by - 1.15f * d))
                scope.drawCircle(color = coreCol.copy(alpha = 0.92f * pulse), radius = bulbR, center = Offset(bx, by))
                idx++
            }
        }
    }

    /**
     * 前景厚积雪唇（画在 3D 小四角星与地面雪球之上）：雪厚时自然漫上来温柔挡住绿色底角尖尖！
     */
    fun drawForegroundSnowLip(
        scope: DrawScope,
        rim: InputRimGeometry,
        isDark: Boolean,
        opacityScale: Float,
        customHex: String?
    ) {
        if (!rim.valid || maxSnowDp() <= 1.6f) return
        val (_, topColor, midColor) = resolveSnowColors(isDark, customHex)
        drawDriftBlanket(scope, rim, topColor, midColor, opacityScale, heightRatio = 0.76f, overhang = false)
    }

    private fun drawDriftBlanket(
        scope: DrawScope,
        rim: InputRimGeometry,
        topColor: Color,
        midColor: Color,
        opacityScale: Float,
        heightRatio: Float,
        overhang: Boolean
    ) {
        val maxHDp = maxSnowDp() * heightRatio
        if (maxHDp <= 0.25f) return
        val d = rim.density
        val maxHPx = maxHDp * d
        val alphaTop = min(0.96f, 0.48f + opacityScale * 0.50f)
        val alphaMid = min(0.86f, 0.34f + opacityScale * 0.48f)

        val path = Path().apply {
            moveTo(rim.inputLeft, rim.inputTop + 2.0f * d)
            var prevX = rim.inputLeft
            var prevY = rim.inputTop
            for (i in 0 until DRIFT_BINS) {
                val t = i.toFloat() / (DRIFT_BINS - 1)
                val x = rim.inputLeft + rim.span * t
                val hDp = max(0f, (snowBins[i] + if (snowBins[i] > 0.6f) snowRipple[i] * 0.8f else 0f) * heightRatio)
                val y = rim.inputTop - hDp * d
                if (i == 0) {
                    lineTo(x, y)
                } else {
                    quadraticBezierTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
                }
                prevX = x
                prevY = y
            }
            lineTo(rim.inputRight, rim.inputTop + 2.0f * d)
            if (overhang) {
                val avgThick = min(1f, maxHDp / 11f)
                quadraticBezierTo(
                    rim.inputLeft + rim.span * 0.5f,
                    rim.inputTop + (2.0f + avgThick * 2.2f) * d,
                    rim.inputLeft,
                    rim.inputTop + 2.0f * d
                )
            }
            close()
        }

        val brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to topColor.copy(alpha = alphaTop),
                0.70f to midColor.copy(alpha = alphaMid),
                1f to midColor.copy(alpha = 0.04f)
            ),
            startY = rim.inputTop - maxHPx,
            endY = rim.inputTop + 3.2f * d
        )
        scope.drawPath(path = path, brush = brush)
    }

    private fun drawSnowParticle(
        scope: DrawScope,
        x: Float,
        y: Float,
        rPx: Float,
        isCrystal: Boolean,
        color: Color,
        alpha: Float
    ) {
        if (alpha <= 0.01f) return
        val c = color.copy(alpha = alpha)
        if (isCrystal) {
            val s = rPx * 1.4f
            val diag = s * 0.65f
            val stroke = max(1f, rPx * 0.42f)
            scope.drawLine(c, Offset(x - s, y), Offset(x + s, y), strokeWidth = stroke, cap = StrokeCap.Round)
            scope.drawLine(c, Offset(x, y - s), Offset(x, y + s), strokeWidth = stroke, cap = StrokeCap.Round)
            scope.drawLine(c, Offset(x - diag, y - diag), Offset(x + diag, y + diag), strokeWidth = stroke, cap = StrokeCap.Round)
            scope.drawLine(c, Offset(x + diag, y - diag), Offset(x - diag, y + diag), strokeWidth = stroke, cap = StrokeCap.Round)
        } else {
            scope.drawCircle(color = c, radius = rPx, center = Offset(x, y))
        }
    }
}

/**
 * 统一雪色色板：确保飘雪、积雪毯、落雪团、四角星头顶/肚皮/全身软雪、
 * 3D 磨砂雪球、雪塔、小雪人、bug 雪饼与溅雪粉屑 100% 同步同一雪色！
 */
internal data class SnowPalette(
    val flake: Color,
    val bright: Color,
    val body: Color,
    val mid: Color,
    val shadow: Color,
    val rim: Color,
    val haloLight: Color,
    val carveDark: Color,
    val carveMid: Color
)

private fun tintSnowTone(base: Color, chromaBoost: Float, valueScale: Float, baseDrop: Float = 0f): Color {
    // 沿白点方向放大色相差值，避免淡粉/淡薄荷/暖奶霜压暗时发灰变脏
    val dr = 1f - base.red
    val dg = 1f - base.green
    val db = 1f - base.blue
    val r = ((1f - dr * chromaBoost - baseDrop) * valueScale).coerceIn(0f, 1f)
    val g = ((1f - dg * chromaBoost - baseDrop) * valueScale).coerceIn(0f, 1f)
    val b = ((1f - db * chromaBoost - baseDrop) * valueScale).coerceIn(0f, 1f)
    return Color(r, g, b, 1f)
}

internal fun resolveSnowPalette(isDark: Boolean, customHex: String?): SnowPalette {
    val custom = parseHexColorOrNull(customHex)
    if (custom != null) {
        return SnowPalette(
            flake = custom,
            bright = tintSnowTone(custom, chromaBoost = 0.34f, valueScale = 1.0f),
            body = tintSnowTone(custom, chromaBoost = 0.88f, valueScale = 0.995f, baseDrop = 0.008f),
            mid = tintSnowTone(custom, chromaBoost = 1.55f, valueScale = 0.975f, baseDrop = 0.045f),
            shadow = tintSnowTone(custom, chromaBoost = 2.25f, valueScale = 0.92f, baseDrop = 0.105f),
            rim = tintSnowTone(custom, chromaBoost = 1.25f, valueScale = 0.985f, baseDrop = 0.025f),
            haloLight = tintSnowTone(custom, chromaBoost = 3.2f, valueScale = 0.72f, baseDrop = 0.28f),
            carveDark = tintSnowTone(custom, chromaBoost = 3.1f, valueScale = 0.78f, baseDrop = 0.22f),
            carveMid = tintSnowTone(custom, chromaBoost = 2.45f, valueScale = 0.86f, baseDrop = 0.14f)
        )
    }
    return if (isDark) {
        SnowPalette(
            flake = Color(0xFFF6ECEA),
            bright = Color(0xFFFFFAF8),
            body = Color(0xFFF6EFED),
            mid = Color(0xFFE7DCD8),
            shadow = Color(0xFFCABBB6),
            rim = Color(0xFFEFE4E0),
            haloLight = Color(0xFF7D6B67),
            carveDark = Color(0xFFA08D88),
            carveMid = Color(0xFFBCA8A3)
        )
    } else {
        SnowPalette(
            flake = Color(0xFFBCCEE0),
            bright = Color(0xFFFFFFFF),
            body = Color(0xFFF8FBFF),
            mid = Color(0xFFE1ECF7),
            shadow = Color(0xFFC6D8EB),
            rim = Color(0xFFD8E6F4),
            haloLight = Color(0xFF6688AC),
            carveDark = Color(0xFF84A0BE),
            carveMid = Color(0xFFA6C0DA)
        )
    }
}

internal fun parseHexColorOrNull(raw: String?): Color? {
    val clean = raw?.trim()?.removePrefix("#")?.takeIf { it.length == 6 || it.length == 8 } ?: return null
    val parsed = clean.toLongOrNull(16) ?: return null
    return if (clean.length == 6) Color((0xFF000000L or parsed).toInt()) else Color(parsed.toInt())
}

/**
 * 独立飘雪渲染层（当仅开启飘雪、未开启小四角星时独立驱动帧循环；两者同开时由联合舞台共用同一帧同步渲染）
 */
@Composable
fun SeasonalSnowStandaloneOverlay(
    snowState: SeasonalSnowFieldState,
    rim: InputRimGeometry,
    isDark: Boolean,
    bandHeightDp: Float,
    opacityScale: Float,
    customHex: String?,
    modifier: Modifier = Modifier
) {
    var frameTick by remember { mutableLongStateOf(0L) }
    val currentRim by rememberUpdatedState(rim)
    val currentBandHeightDp by rememberUpdatedState(bandHeightDp)
    LaunchedEffect(rim.valid) {
        if (!rim.valid) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.032f)
                lastNs = nowNs
                val liveRim = currentRim
                if (liveRim.valid) {
                    snowState.step(dt, liveRim, currentBandHeightDp, petCatchFlake = null)
                }
                frameTick = nowNs
            }
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        frameTick // subscribe
        snowState.drawSnowBackLayer(this, currentRim, isDark, currentBandHeightDp, opacityScale, customHex)
    }
}

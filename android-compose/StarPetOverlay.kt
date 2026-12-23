package com.starrimpet.compose

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.icu.util.ChineseCalendar
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Android 13+ AGSL RuntimeShader：1:1 复刻沙盒真 3D SDF 光线步进 QQ 糖四角星
 * 含：真 3D 光线步进小巧毛绒圣诞帽（立体环套顶角+3轴软垂毛球+纯哑光羊羔绒+真实接触阴影）、
 * 3D 体积雪帽、肚皮滑冰沾雪、全身覆雪微胖蓬松星、自下而上生长的 3D 折射大冰块+冰裂纹、清透贴屏压印！
 */
private const val GUMMY_STAR_AGSL = """
uniform float2 uResolution;
uniform float uYaw;
uniform float uPitch;
uniform float uRoll;
uniform float uPuff;
uniform float2 uSquash;
uniform float uFrost;
uniform float uHeadSnow;
uniform float uBellySnow;
uniform float uFaceSnow;
uniform float uSnowCoat;
uniform float uIceBlock;
uniform float uIceCrack;
uniform float uGlassPress;
uniform float uThemeMode;
uniform float3 uThemeCol;
uniform float3 uSnowBright;
uniform float3 uSnowMid;
uniform float3 uSnowShadow;
uniform float uHatOn;
uniform float3 uHatSway;
uniform float uSquash3D;
uniform float uBendFwd;

float hash31s(float3 p) {
    p = fract(p * 0.3183099 + float3(0.11, 0.17, 0.23));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float vnoise3s(float3 p) {
    float3 i = floor(p);
    float3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash31s(i + float3(0.0, 0.0, 0.0));
    float n100 = hash31s(i + float3(1.0, 0.0, 0.0));
    float n010 = hash31s(i + float3(0.0, 1.0, 0.0));
    float n110 = hash31s(i + float3(1.0, 1.0, 0.0));
    float n001 = hash31s(i + float3(0.0, 0.0, 1.0));
    float n101 = hash31s(i + float3(1.0, 0.0, 1.0));
    float n011 = hash31s(i + float3(0.0, 1.0, 1.0));
    float n111 = hash31s(i + float3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    float nxy0 = mix(nx00, nx10, f.y);
    float nxy1 = mix(nx01, nx11, f.y);
    return mix(nxy0, nxy1, f.z);
}

float3x3 rotMatrix(float yaw, float pitch, float roll) {
    float cy = cos(yaw), sy = sin(yaw);
    float cp = cos(pitch), sp = sin(pitch);
    float cr = cos(roll), sr = sin(roll);
    float3x3 ry = float3x3(cy, 0.0, -sy,  0.0, 1.0, 0.0,  sy, 0.0, cy);
    float3x3 rx = float3x3(1.0, 0.0, 0.0,  0.0, cp, sp,  0.0, -sp, cp);
    float3x3 rz = float3x3(cr, sr, 0.0,  -sr, cr, 0.0,  0.0, 0.0, 1.0);
    return rz * rx * ry;
}

float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}
float smax(float a, float b, float k) {
    return -smin(-a, -b, k);
}

float3 evalQuadBezier(float3 a, float3 b, float3 c, float t) {
    float u = 1.0 - t;
    return u * u * a + 2.0 * u * t * b + t * t * c;
}

float3 evalQuadBezierDeriv(float3 a, float3 b, float3 c, float t) {
    return 2.0 * (1.0 - t) * (b - a) + 2.0 * t * (c - b);
}

// 空心软布耷拉感：前半截撑圆包裹顶角，过折点后半截受重力自然压扁贴垂 + 零坑洼一体平滑二次贝塞尔锥！
float sdSoftSlouchHatCloth(float3 p, float3 a, float3 b, float3 c, float rBase, float rTip, out float outT, out float outFoldCrease) {
    float bestT = 0.0;
    float bestD2 = 1e9;
    for (int i = 0; i <= 10; i++) {
        float ti = float(i) / 10.0;
        float3 q = evalQuadBezier(a, b, c, ti) - p;
        float d2 = dot(q, q);
        if (d2 < bestD2) { bestD2 = d2; bestT = ti; }
    }
    float t = bestT;
    float3 dd = 2.0 * (a - 2.0 * b + c);
    for (int j = 0; j < 2; j++) {
        float3 q = evalQuadBezier(a, b, c, t) - p;
        float3 d1 = evalQuadBezierDeriv(a, b, c, t);
        float num = dot(q, d1);
        float den = dot(d1, d1) + max(0.0, dot(q, dd));
        if (den > 0.001) {
            float stepT = clamp(num / den, -0.09, 0.09);
            float candT = clamp(t - stepT, 0.0, 1.0);
            float3 cq = evalQuadBezier(a, b, c, candT) - p;
            if (dot(cq, cq) < bestD2) {
                t = candT;
                bestD2 = dot(cq, cq);
            }
        }
    }
    float3 center = evalQuadBezier(a, b, c, t);
    float3 tanDir = normalize(evalQuadBezierDeriv(a, b, c, t));
    float3 sideZ = normalize(cross(tanDir, float3(0.0, 0.0, 1.0)) + float3(0.0, 0.0001, 0.0));
    float3 diff = p - center;

    float collapse = smoothstep(0.36, 0.85, t);
    float flatScale = mix(1.0, 1.48, collapse);
    float3 localDiff = diff + sideZ * (dot(diff, sideZ) * (flatScale - 1.0));
    localDiff.z *= mix(0.88, 1.24, collapse);

    float rad = mix(rBase, rTip, pow(t, 0.84));
    float bendSide = smoothstep(0.10, 0.82, -dot(diff, sideZ) / max(0.04, rad));
    float bendZone = smoothstep(0.22, 0.50, t) * smoothstep(0.95, 0.56, t);
    outFoldCrease = bendSide * bendZone;
    float softPinch = 0.005 * outFoldCrease;
    outT = t;
    return (length(localDiff) - (rad - softPinch)) * 0.62;
}

float3 toHatLocal(float3 po, float hs) {
    // v4.4 修复左侧白帽檐穿帮：略微下沉紧扣顶角两坡 + 柔和斜扣 ~13.5° 让左侧帽檐 360° 严密包合不悬空！
    float3 anchor = float3(0.014, mix(0.476, 0.448, uPuff), 0.0);
    float3 ph = (po - anchor) / hs;
    float ct = 0.9724, st = 0.2334;
    ph.xy = float2(ct * ph.x - st * ph.y, st * ph.x + ct * ph.y);
    ph.yz = float2(0.9975 * ph.y + 0.0698 * ph.z, -0.0698 * ph.y + 0.9975 * ph.z);
    return ph;
}

float evalHatObj(float3 po, out float outWoolMask, out float outFoldCrease, out float outHatT) {
    float hs = max(0.08, smoothstep(0.0, 1.0, uHatOn));
    float3 ph = toHatLocal(po, hs);

    // 1. 宏观零坑洼、360° 厚实饱满包死左右两坡与红帽底座的纯白羊羔绒宽帽檐
    float3 pbEll = float3(ph.x * 0.94, ph.y, ph.z * 0.92);
    float rMajor = mix(0.184, 0.234, uPuff);
    float rTube  = 0.072;
    float cuffHalfH = 0.036;
    float2 qCuff = float2(length(pbEll.xz) - rMajor, max(abs(pbEll.y) - cuffHalfH, 0.0));
    float dBrim = length(qCuff) - rTube;

    // 2. 空心软塌自然垂落的真丝绒帽身（底座稳稳嵌在白帽檐内圈，左右前后绝不漏红！）
    float sx = uHatSway.x;
    float sy = uHatSway.y;
    float sz = uHatSway.z;
    float3 bezA = float3(0.012, 0.036, 0.000);
    float3 bezB = float3(0.145 + sx * 0.048, 0.442 + sy * 0.024 - abs(sx) * 0.015, 0.006 + sz * 0.030);
    float3 bezC = float3(0.326 + sx * 0.160, 0.024 + sy * 0.064 - abs(sx) * 0.028, 0.056 + sz * 0.082);
    float rBase = mix(0.188, 0.236, uPuff);
    float rTip  = 0.026;

    float dCloth = sdSoftSlouchHatCloth(ph, bezA, bezB, bezC, rBase, rTip, outHatT, outFoldCrease);
    dCloth = smax(dCloth, -(ph.y - 0.022), 0.022);

    // 3. 垂在右侧前景的纯白圆润软绵绒球
    float3 tipTan = normalize(evalQuadBezierDeriv(bezA, bezB, bezC, 1.0));
    float3 pPom = bezC + tipTan * 0.048;
    float dPom = length(ph - pPom) - 0.086;

    float dWool = min(dBrim, dPom);
    outWoolMask = smoothstep(0.005, -0.005, dWool - dCloth);
    return smin(dCloth, dWool, 0.005) * hs;
}

// 三阶段物理积雪：四角星自然积雪（先左右两个水平小肩膀 → 再顶角一小撮 → 最后连成上半身厚软雪毯！）
float evalShoulderFirstSnow(float3 po, float dStar, float effHeadSnow, out float outSnowBlend) {
    float hs = smoothstep(0.0, 1.0, effHeadSnow);
    float sShoulder = smoothstep(0.02, 0.50, hs);
    float sTip      = smoothstep(0.28, 0.78, hs);
    float sBridge   = smoothstep(0.54, 1.00, hs);

    float ax = abs(po.x);
    float3 pSh = float3(ax - mix(0.42, 0.36, sBridge), po.y - mix(0.135, 0.175, sShoulder), po.z - 0.012);
    float angS = -0.34;
    float2 pShRot = float2(cos(angS) * pSh.x - sin(angS) * pSh.y, sin(angS) * pSh.x + cos(angS) * pSh.y);
    float3 qSh = float3(pShRot.x * 0.52, pShRot.y * 1.25, pSh.z * 0.92);
    float dShoulder = length(qSh) - mix(0.018, 0.165, sShoulder);

    float3 pTip = float3(po.x * 0.92, (po.y - (0.655 + 0.035 * sTip)) * 1.12, (po.z - 0.014) * 0.92);
    float dTip = length(pTip) - mix(0.006, 0.150, sTip);

    float3 pMid = float3((ax - 0.21) * 0.74, (po.y - 0.365) * 0.88, (po.z - 0.018) * 0.90);
    float dBridge = length(pMid) - mix(0.005, 0.195, sBridge);

    float dSnow = dShoulder;
    if (sTip > 0.01) dSnow = smin(dSnow, dTip, 0.075);
    if (sBridge > 0.01) dSnow = smin(dSnow, dBridge, 0.095);

    float snowShell = dStar - mix(0.024, 0.088, hs);
    dSnow = smax(dSnow, snowShell, 0.042);
    dSnow = smax(dSnow, -(po.y - 0.010), 0.042);

    float dMerged = smin(dStar, dSnow, 0.022);
    outSnowBlend = smoothstep(0.022, -0.014, dSnow - dStar) * smoothstep(0.02, 0.12, hs);
    return dMerged;
}

// 礼盒砸脸专属：正面 3D 蓬松粉雪糊脸团（真正拍在正脸 +Z 曲面上的不规则立体雪饼，绝不跑到两肩！）
float evalFaceSnowSplat(float3 po, float dStar, float faceSnowAmt, out float outFaceBlend) {
    float fs = smoothstep(0.0, 1.0, faceSnowAmt);
    float ripple = 0.028 * sin(po.x * 15.0 + po.y * 12.0 + 0.7) + 0.020 * cos(po.y * 18.0 - po.x * 13.0 - 0.5);
    float3 pMain = float3((po.x - 0.015) * 1.06, (po.y - 0.03) * 1.12, (po.z - 0.25) * 1.50);
    float dMain = length(pMain) - (mix(0.03, 0.295, fs) + ripple * fs);
    float3 pLobe1 = float3((po.x + 0.20) * 1.15, (po.y - 0.15) * 1.15, (po.z - 0.21) * 1.65);
    float dLobe1 = length(pLobe1) - mix(0.01, 0.105, fs);
    float3 pLobe2 = float3((po.x - 0.18) * 1.20, (po.y + 0.14) * 1.20, (po.z - 0.21) * 1.65);
    float dLobe2 = length(pLobe2) - mix(0.01, 0.092, fs);

    float dSplat = smin(dMain, dLobe1, 0.045);
    dSplat = smin(dSplat, dLobe2, 0.045);

    // 严格贴合在四角星正脸 +Z 曲面壳层，绝不透背、绝不爬两肩，也不碰顶角圣诞帽！
    float faceShell = dStar - mix(0.016, 0.062, fs);
    dSplat = smax(dSplat, faceShell, 0.030);
    dSplat = smax(dSplat, -(po.z - 0.04), 0.030);

    float dMerged = smin(dStar, dSplat, 0.016);
    outFaceBlend = smoothstep(0.018, -0.012, dSplat - dStar) * smoothstep(0.02, 0.12, fs);
    return dMerged;
}

float sdGemini2D(float2 p, float puff, out float dMaxOut) {
    float eps = mix(0.044, 0.058, puff);
    float2 q = sqrt(p * p + eps * eps) - eps;
    float L = mix(0.68, 0.65, puff);
    float D = mix(0.92, 1.88, puff);
    float Rc = sqrt(D * D + (D - L) * (D - L));
    float dStar = max(Rc - length(q - float2(D, D)), length(p) - 1.08);
    dMaxOut = sqrt(2.0) * D - Rc;
    return dStar;
}

float starFieldObj(float3 po) {
    float3 qv = po;
    float guard = 1.0;

    // 真 3D 体积守恒果冻挤压（告别 2D 纸片压扁：压矮时前后 Z 厚度同步圆润鼓胖！）
    if (abs(uSquash3D) > 0.001) {
        float sq = clamp(uSquash3D, -0.24, 0.28);
        float sy = 1.0 - sq * 0.42;
        float sLat = 1.0 / sqrt(max(0.62, sy));
        float belly = smoothstep(0.45, -0.55, qv.y) * max(0.0, sq);
        float sx = sLat * (1.0 + 0.06 * belly);
        float sz = sLat * (1.0 + 0.48 * max(0.0, sq) + 0.18 * belly);
        qv.y = (qv.y + 0.62) / sy - 0.62;
        qv.x /= sx;
        qv.z /= sz;
        guard = min(guard, min(sy, 1.0 / max(sx, sz)));
    }

    // 柔和真 3D 前倾弯腰（不扯皮、不毁轮廓，立体自然！）
    if (abs(uBendFwd) > 0.001) {
        float bf = clamp(uBendFwd, -0.45, 0.58);
        float h = clamp((qv.y + 0.45) / 1.15, 0.0, 1.15);
        float ang = bf * h * h * 0.72;
        float cb = cos(ang), sb = sin(ang);
        float2 yz = float2(qv.y + 0.28, qv.z);
        qv.y = cb * yz.x + sb * yz.y - 0.28;
        qv.z = -sb * yz.x + cb * yz.y;
        float mid = exp(-dot(qv.xy, qv.xy) * 2.0);
        qv.z /= (1.0 + 0.26 * abs(bf) * mid);
        guard *= 0.80;
    }

    float dMax;
    float d2 = sdGemini2D(qv.xy, uPuff, dMax);
    float qRaw = 1.0 + d2 / max(dMax, 0.28);
    float q = 0.5 * (qRaw + sqrt(qRaw * qRaw + 0.025));
    float T = mix(0.31, 0.36, uPuff);
    float zNorm = qv.z / T;
    return (sqrt(q * q + zNorm * zNorm) - 1.0) * 0.32 * guard;
}

float evalSceneWorld(float3 pw, float3x3 invRot, out float4 outMat, out float3 outHatMeta) {
    float glassZ = mix(0.90, 0.255, uGlassPress);
    float3 pwDef = pw;
    float outGlassContact = 0.0;
    if (uGlassPress > 0.01) {
        float pen = max(0.0, pw.z - (glassZ - 0.08));
        pwDef.xy /= (1.0 + pen * 0.36 * uGlassPress);
    }
    float3 po = invRot * pwDef;
    float dStar = starFieldObj(po);
    if (uSnowCoat > 0.01) {
        float fluff = 0.007 * sin(pw.x * 16.0 + pw.y * 13.0) + 0.005 * cos(pw.y * 19.0 - pw.z * 14.0);
        dStar -= (0.048 + fluff) * uSnowCoat;
    }
    if (uGlassPress > 0.01) {
        float dGlass = pw.z - glassZ;
        float before = dStar;
        dStar = smax(dStar, dGlass, 0.036);
        float inBody = smoothstep(0.030, -0.006, before);
        outGlassContact = smoothstep(0.040, 0.003, abs(pw.z - glassZ)) * inBody * uGlassPress;
    }
    float outSnowBlend = 0.0;
    float dBody = dStar;
    float effHeadSnow = uHeadSnow * (1.0 - smoothstep(0.15, 0.65, uHatOn));
    if (effHeadSnow > 0.015) {
        dBody = evalShoulderFirstSnow(po, dStar, effHeadSnow, outSnowBlend);
    }
    if (uFaceSnow > 0.015) {
        float faceBlend = 0.0;
        dBody = evalFaceSnowSplat(po, dBody, uFaceSnow, faceBlend);
        outSnowBlend = max(outSnowBlend, faceBlend);
    }

    float hatRedMask = 0.0;
    float hatWoolMask = 0.0;
    float hatAO = 0.0;
    float foldCrease = 0.0;
    float hatT = 0.0;
    if (uHatOn > 0.04) {
        float hs = max(0.08, smoothstep(0.0, 1.0, uHatOn));
        float3 phCheck = toHatLocal(po, hs);
        // 严丝合缝绝对零穿模数学锁：帽子套稳后，顶角尖尖安全收束于帽腔内部（ph.y <= 0.105），
        // 无论怎么吹胖、空翻、歪头、高速甩尾，星角绝不可能从任何角度捅穿红帽或白帽檐！
        float tuckAmt = smoothstep(0.30, 0.90, uHatOn);
        if (tuckAmt > 0.01) {
            float dTucked = smax(dBody, phCheck.y - 0.105, 0.036);
            dBody = mix(dBody, dTucked, tuckAmt);
        }
        float woolPart;
        float dHat = evalHatObj(po, woolPart, foldCrease, hatT);
        float isHat = smoothstep(0.005, -0.003, dHat - dBody);
        hatRedMask = isHat * (1.0 - woolPart);
        hatWoolMask = isHat * woolPart;
        hatAO = smoothstep(0.11, 0.0, dHat) * (1.0 - isHat) * smoothstep(0.0, 1.0, uHatOn);
        dBody = min(dBody, dHat);
    }

    outMat = float4(outSnowBlend, outGlassContact, hatRedMask, hatWoolMask);
    outHatMeta = float3(hatAO, foldCrease, hatT);
    return dBody;
}

float mapWorld(float3 pw, float3x3 invRot) {
    if (length(pw) > 1.42) return length(pw) - 1.12;
    float4 mat;
    float3 hatMeta;
    return evalSceneWorld(pw, invRot, mat, hatMeta);
}

float sdIceCubeWorld(float3 p) {
    float3 q = p - float3(0.0, 0.06, 0.0);
    q.x *= (1.0 + q.y * 0.12);
    float facet = 0.012 * sin(p.x * 7.2 + p.y * 5.4) + 0.009 * cos(p.y * 8.6 - p.z * 6.2);
    float3 halfExt = float3(0.52, 0.53, 0.38);
    float3 d = abs(q) - halfExt;
    float dBox = length(max(d, 0.0)) + min(max(d.x, max(d.y, d.z)), 0.0) - 0.12 + facet;
    float iceTopY = mix(-0.62, 0.76, uIceBlock) + 0.028 * sin(p.x * 11.0 + p.z * 8.0);
    return smax(dBox, p.y - iceTopY, 0.042);
}

float3 calcIceNormal(float3 p) {
    float e = 0.003;
    return normalize(float3(
        sdIceCubeWorld(p + float3(e, 0.0, 0.0)) - sdIceCubeWorld(p - float3(e, 0.0, 0.0)),
        sdIceCubeWorld(p + float3(0.0, e, 0.0)) - sdIceCubeWorld(p - float3(0.0, e, 0.0)),
        sdIceCubeWorld(p + float3(0.0, 0.0, e)) - sdIceCubeWorld(p - float3(0.0, 0.0, e))
    ));
}

float3 calcNormalWorld(float3 pw, float3x3 invRot) {
    float e = 0.003;
    return normalize(float3(
        mapWorld(pw + float3(e, 0.0, 0.0), invRot) - mapWorld(pw - float3(e, 0.0, 0.0), invRot),
        mapWorld(pw + float3(0.0, e, 0.0), invRot) - mapWorld(pw - float3(0.0, e, 0.0), invRot),
        mapWorld(pw + float3(0.0, 0.0, e), invRot) - mapWorld(pw - float3(0.0, 0.0, e), invRot)
    ));
}

float3 gummyColor(float3 po) {
    if (uThemeMode > 0.5) {
        float3 lightT = mix(uThemeCol, float3(1.0, 0.96, 0.98), 0.48);
        float3 coolT  = mix(uThemeCol, float3(0.42, 0.76, 1.0), 0.36);
        float3 warmT  = mix(uThemeCol, float3(1.0, 0.80, 0.38), 0.34);
        float3 col = mix(uThemeCol, lightT, smoothstep(-0.2, 0.6, po.y + po.z * 0.3));
        col = mix(col, coolT, smoothstep(0.15, 0.62, po.x));
        col = mix(col, warmT, smoothstep(0.15, 0.62, -po.x));
        return col;
    }
    float3 cDeepBlue = float3(0.06, 0.45, 0.99);
    float3 cSkyBlue  = float3(0.18, 0.65, 1.00);
    float3 cPink     = float3(1.00, 0.26, 0.43);
    float3 cYellow   = float3(1.00, 0.76, 0.07);
    float3 cGreen    = float3(0.04, 0.85, 0.53);
    float3 col = mix(cDeepBlue, cSkyBlue, smoothstep(-0.18, 0.62, po.x * 0.8 + po.z * 0.35));
    float wTop    = smoothstep(0.12, 0.58, po.y - abs(po.x) * 0.28);
    float wLeft   = smoothstep(0.10, 0.56, -po.x - abs(po.y) * 0.26);
    float wBottom = smoothstep(0.14, 0.60, -po.y - max(0.0, po.x) * 0.48);
    col = mix(col, cPink,   wTop);
    col = mix(col, cGreen,  wBottom * (1.0 - wTop));
    col = mix(col, cYellow, wLeft);
    return col;
}

half4 main(float2 fragCoord) {
    float2 vUv = float2(
        (fragCoord.x / max(1.0, uResolution.x)) * 2.0 - 1.0,
        1.0 - (fragCoord.y / max(1.0, uResolution.y)) * 2.0
    );
    // v4.4 改用真 3D 体积守恒果冻挤压 uSquash3D，彻底告别 2D uvDef 纸片压扁！
    float2 uvDef = vUv;
    float camZ = mix(2.55, 2.34, uGlassPress);
    float3 ro = float3(0.0, 0.0, camZ);
    float3 rd = normalize(float3(uvDef * 1.38, -2.20));
    float3x3 invRot = rotMatrix(uYaw, uPitch, uRoll);

    float r2d = length(uvDef);
    float quadMask = smoothstep(0.98, 0.60, length(vUv));
    float aura = exp(-r2d * r2d * 2.8) * 0.15 * quadMask;
    float3 auraCol = uThemeMode > 0.5 ? mix(uThemeCol, float3(1.0), 0.25) : float3(0.28, 0.68, 1.0);

    float glassShadow = 0.0;
    if (uGlassPress > 0.01) {
        float3x3 fwdR = float3x3(
            invRot[0][0], invRot[1][0], invRot[2][0],
            invRot[0][1], invRot[1][1], invRot[2][1],
            invRot[0][2], invRot[1][2], invRot[2][2]
        );
        float3 tipW = fwdR * float3(0.0, 0.18, 0.27);
        float2 tipUv = tipW.xy * 2.20 / (1.38 * max(0.4, camZ - tipW.z));
        float2 dd = (uvDef - tipUv) * float2(0.96, 1.02);
        float dTip = length(dd);
        glassShadow = (exp(-dTip * dTip * 16.0) * 0.10 + exp(-dTip * dTip * 44.0) * 0.05) * uGlassPress * quadMask;
    }

    bool hitIce = false;
    float tIce = 1.05;
    if (uIceBlock > 0.02) {
        for (int i = 0; i < 40; i++) {
            float3 pi = ro + rd * tIce;
            float di = sdIceCubeWorld(pi);
            if (di < 0.0020) { hitIce = true; break; }
            tIce += di * 0.78;
            if (tIce > 3.6) break;
        }
    }

    float3 roStar = ro;
    float3 rdStar = rd;
    float3 pIce = float3(0.0);
    float3 Nice = float3(0.0, 0.0, 1.0);
    if (hitIce) {
        pIce = ro + rd * tIce;
        Nice = calcIceNormal(pIce);
        roStar = pIce;
        rdStar = normalize(rd - Nice * (0.14 * uIceBlock));
    }

    float t = hitIce ? 0.02 : (uHatOn > 0.04 ? 0.88 : 1.15);
    bool hit = false;
    float stepScale = uHatOn > 0.04 ? 0.66 : 0.74;
    for (int i = 0; i < 64; i++) {
        float3 pw = roStar + rdStar * t;
        float d = mapWorld(pw, invRot);
        if (d < 0.0012) { hit = true; break; }
        t += d * stepScale;
        if (t > 3.9) break;
    }

    if (!hit && !hitIce) {
        float bgA = clamp(aura + glassShadow, 0.0, 1.0);
        float3 bgCol = mix(auraCol, float3(0.38, 0.50, 0.64), glassShadow / max(0.001, bgA));
        return half4(half3(bgCol * bgA), half(bgA));
    }

    float3 col = float3(0.0);
    float edgeAA = 0.0;

    if (hit) {
        float3 pw = roStar + rdStar * t;
        float4 mat;
        float3 hatMeta;
        evalSceneWorld(pw, invRot, mat, hatMeta);
        float snowBlend = mat.x;
        float glassKiss = mat.y;
        float hatRedMask = mat.z;
        float hatWoolMask = mat.w;
        float hatAO = hatMeta.x;
        float foldCrease = hatMeta.y;
        float hatT = hatMeta.z;
        float hatMask = clamp(hatRedMask + hatWoolMask, 0.0, 1.0);
        float3 N = calcNormalWorld(pw, invRot);
        float3 V = -rdStar;
        float3 po = invRot * pw;

        float ndv = clamp(dot(N, V), 0.0, 1.0);
        float fresnel = pow(1.0 - ndv, 2.5);

        float3 baseCol = gummyColor(po);
        float3 H1 = normalize(float3(0.59, 0.61, 0.53));
        float3 H2 = normalize(float3(-0.60, -0.58, 0.55));
        float nh1 = max(dot(N, H1), 0.0);
        float nh2 = max(dot(N, H2), 0.0);
        float rimInset = smoothstep(0.14, 0.36, ndv);

        float spec1 = (smoothstep(0.962, 0.986, nh1) * 0.94 + pow(nh1, 24.0) * 0.14) * rimInset;
        float spec2 = (smoothstep(0.966, 0.988, nh2) * 0.88 + pow(nh2, 24.0) * 0.12) * rimInset;

        float wrapDiff = 0.84 + 0.18 * max(dot(N, normalize(float3(0.15, 0.35, 0.92))), 0.0);
        float3 gummyLit = baseCol * wrapDiff;
        gummyLit = mix(gummyLit, baseCol * 1.15 + float3(0.16, 0.26, 0.34), fresnel * 0.45);

        if (uFrost > 0.01) {
            float topMask = smoothstep(-0.15, 0.65, N.y);
            float3 frostCol = mix(uSnowMid, uSnowBright, topMask);
            gummyLit = mix(gummyLit, frostCol, uFrost * (0.48 + 0.38 * topMask + 0.25 * fresnel));
        }
        float clearcoat = clamp(spec1 + spec2, 0.0, 0.95);
        clearcoat *= (1.0 - smoothstep(0.18, 0.68, glassKiss) * 0.85);
        clearcoat *= (1.0 - hatAO * 0.85) * (1.0 - snowBlend * 0.95);
        gummyLit = mix(gummyLit, float3(1.0), clearcoat);

        if (uGlassPress > 0.01) {
            float glassZ = mix(0.90, 0.255, uGlassPress);
            float distToGlass = abs(pw.z - glassZ);
            float patchCore = smoothstep(0.20, 0.72, glassKiss);
            float contactHalo = smoothstep(0.075, 0.010, distToGlass) * (1.0 - patchCore * 0.60) * uGlassPress;
            gummyLit *= (1.0 - contactHalo * 0.09);
            float3 softPressedCol = mix(baseCol, baseCol * baseCol * 0.92 + baseCol * 0.28, 0.32) * 0.88;
            gummyLit = mix(gummyLit, softPressedCol, patchCore * 0.72);
        }

        float activeSnowCap = max(uHeadSnow, uFaceSnow);
        if (activeSnowCap > 0.02 && snowBlend < 0.55) {
            float underCapAO = smoothstep(0.0, 0.52, snowBlend + 0.18) * (1.0 - snowBlend);
            gummyLit *= (1.0 - underCapAO * 0.14 * activeSnowCap);
        }
        if (hatAO > 0.005) {
            gummyLit *= (1.0 - hatAO * 0.28);
        }

        // 纯哑光绵软粉雪质感（零珠光、零塑料反光！高频粉雪微粒 + 平缓柔光漫反射）
        float3 snowLightDir = normalize(float3(-0.32, 0.74, 0.58));
        float snowGrain = vnoise3s(po * 95.0 + float3(1.7, 3.1, 2.5)) - 0.5;
        float snowDiff = clamp(dot(N, snowLightDir) * 0.40 + 0.62 + snowGrain * 0.06, 0.0, 1.0);
        float3 snowLit = mix(uSnowShadow, uSnowMid, smoothstep(0.16, 0.58, snowDiff));
        snowLit = mix(snowLit, uSnowBright, smoothstep(0.48, 0.92, snowDiff) * 0.88);
        snowLit += float3(0.03) * snowGrain;

        float coatMask = 0.0;
        if (uSnowCoat > 0.01) {
            float cWave = 0.055 * sin(pw.x * 11.0 + 0.5) + 0.035 * cos(pw.z * 14.0 - 0.4);
            float coatLine = mix(0.76, -0.84, uSnowCoat) + cWave;
            coatMask = smoothstep(coatLine - 0.18, coatLine + 0.14, pw.y) * smoothstep(0.0, 0.16, uSnowCoat);
        }

        float bellyPatch = 0.0;
        if (uBellySnow > 0.015) {
            float bWave = 0.045 * sin(po.x * 13.0 + 0.5) + 0.032 * cos(po.y * 17.0 - 0.6);
            float frontMask = smoothstep(0.02, 0.17, po.z);
            float lowerMask = smoothstep(0.24, -0.14, po.y + bWave);
            bellyPatch = frontMask * lowerMask * smoothstep(0.04, 0.52, uBellySnow);
        }

        float totalSnow = clamp(max(snowBlend, max(bellyPatch * 0.94, coatMask * 0.93)), 0.0, 1.0);
        col = mix(gummyLit, snowLit, totalSnow);

        // 真 3D 丝绒光学（Velvet Backscatter 正深侧亮）+ 绵软云朵羊羔绒白边（0 坑洼、0 塑料反光！）
        if (hatMask > 0.005) {
            float hs = max(0.08, smoothstep(0.0, 1.0, uHatOn));
            float3 ph = toHatLocal(po, hs);
            float napSilk = vnoise3s(float3(ph.x * 110.0, ph.y * 190.0, ph.z * 110.0));
            float furHair = vnoise3s(ph * 165.0 + float3(3.1, 1.7, 4.9));

            float3 Lkey  = normalize(float3(-0.36, 0.72, 0.58));
            float3 Lfill = normalize(float3(0.55, -0.18, 0.80));
            float keyDiff  = clamp(dot(N, Lkey) * 0.48 + 0.52, 0.0, 1.0);
            float fillDiff = clamp(dot(N, Lfill) * 0.32 + 0.50, 0.0, 1.0);

            // 真丝绒 BRDF：正面深邃樱桃绒红，曲面掠角泛出高级丝绒暖亮
            float velvetBackscatter = pow(1.0 - ndv, 1.65) * smoothstep(0.02, 0.28, ndv);
            float velvetRimGlow     = pow(1.0 - ndv, 2.8) * (0.45 + 0.55 * keyDiff);
            float velvetHighlight   = (velvetBackscatter * 0.78 + velvetRimGlow * 0.52) * (0.42 + 0.58 * keyDiff) * (0.86 + 0.28 * napSilk);
            float drapeShade        = clamp(foldCrease * 0.68 + smoothstep(0.45, 0.88, hatT) * 0.14, 0.0, 0.82);

            float3 velvetCore  = uThemeMode > 0.5 ? (uThemeCol * 0.72) : float3(0.64, 0.045, 0.070);
            float3 velvetMid   = uThemeMode > 0.5 ? mix(uThemeCol, float3(1.0, 0.92, 0.93), 0.14) : float3(0.86, 0.095, 0.115);
            float3 velvetSheen = uThemeMode > 0.5 ? mix(uThemeCol, float3(1.0, 0.94, 0.96), 0.48) : float3(1.00, 0.34, 0.32);
            float3 velvetDeep  = uThemeMode > 0.5 ? (uThemeCol * 0.42) : float3(0.32, 0.015, 0.032);

            float3 redCol = mix(velvetDeep, velvetCore, smoothstep(0.08, 0.62, keyDiff * 0.84 + fillDiff * 0.18));
            redCol = mix(redCol, velvetMid, smoothstep(0.45, 0.92, keyDiff) * 0.55);
            redCol = mix(redCol, velvetSheen, clamp(velvetHighlight * (1.0 - drapeShade * 0.62), 0.0, 0.88));
            redCol = mix(redCol, velvetDeep, drapeShade * 0.55);
            float seamAO = smoothstep(0.10, 0.02, ph.y) * 0.24;
            redCol *= (1.0 - seamAO);

            // 蓬松绵软纯白羊羔绒宽边 & 棉花毛球（90% 洁净雪白 + 10% 呼应雪色，零灰斑！）
            float woolLight = clamp(keyDiff * 0.70 + fillDiff * 0.30, 0.0, 1.0);
            float bottomAO  = smoothstep(-0.82, 0.45, N.y);
            woolLight = clamp(woolLight * (0.78 + 0.22 * bottomAO), 0.0, 1.0);
            float3 lambBright = mix(float3(0.996, 0.996, 0.999), uSnowBright, 0.10);
            float3 lambMid    = mix(float3(0.895, 0.908, 0.934), uSnowMid, 0.10);
            float3 lambShadow = mix(float3(0.735, 0.764, 0.822), uSnowShadow, 0.10);

            float3 woolCol = mix(lambShadow, lambMid, smoothstep(0.14, 0.58, woolLight));
            woolCol = mix(woolCol, lambBright, smoothstep(0.46, 0.90, woolLight) * 0.92);
            float downyRim = pow(1.0 - ndv, 1.45) * (0.38 + 0.62 * bottomAO) * (0.85 + 0.30 * furHair);
            woolCol = mix(woolCol, lambBright, downyRim * 0.55);
            woolCol += float3(0.026) * (furHair - 0.5);

            float woolRatio = hatWoolMask / max(0.001, hatMask);
            float3 hatCol = mix(redCol, woolCol, woolRatio);
            col = mix(col, hatCol, hatMask);
        }

        float plushEdge = smoothstep(0.0, 0.26, ndv + 0.055);
        float starEdge = smoothstep(0.0, 0.14, ndv + 0.03);
        edgeAA = mix(starEdge, plushEdge, hatMask);
    }

    if (hitIce) {
        float iceVis = smoothstep(0.0, 0.16, uIceBlock);
        float iceNdv = clamp(dot(Nice, -rd), 0.0, 1.0);
        float iceFres = pow(1.0 - iceNdv, 2.4);
        float3 iceH1 = normalize(float3(-0.48, 0.66, 0.58));
        float3 iceH2 = normalize(float3(0.55, -0.42, 0.72));
        float iNh1 = max(dot(Nice, iceH1), 0.0);
        float iNh2 = max(dot(Nice, iceH2), 0.0);
        float iceSpec = smoothstep(0.955, 0.988, iNh1) * 0.88 + pow(iNh1, 26.0) * 0.25 + smoothstep(0.968, 0.992, iNh2) * 0.55;
        float topFrost = smoothstep(0.35, 0.88, Nice.y) * 0.42;

        float crackMask = 0.0;
        if (uIceCrack > 0.02) {
            float ang = atan(pIce.y - 0.04, pIce.x + 0.03);
            float rad = length(pIce.xy - float2(-0.03, 0.04));
            float branch1 = abs(sin(ang * 3.0 + rad * 5.5 + 0.4));
            float branch2 = abs(sin(ang * 5.0 - rad * 7.2 - 0.9));
            float c1 = (1.0 - smoothstep(0.0, 0.055, branch1)) * smoothstep(0.62, 0.04, rad);
            float c2 = (1.0 - smoothstep(0.0, 0.048, branch2)) * smoothstep(0.58, 0.08, rad) * smoothstep(0.35, 0.75, uIceCrack);
            crackMask = clamp((c1 + c2) * smoothstep(0.0, 0.35, uIceCrack), 0.0, 1.0);
        }

        float3 iceBodyCol = mix(float3(0.80, 0.93, 1.00), float3(0.97, 0.995, 1.00), iceFres * 0.70 + topFrost);
        float crystalBand = smoothstep(0.18, 0.0, abs(pIce.x * 0.72 + pIce.y * 0.55 - 0.10)) * 0.28;
        float iceEdgeAA = smoothstep(0.0, 0.10, iceNdv + 0.04) * iceVis;

        if (hit) {
            float3 frozenInner = mix(col, float3(0.82, 0.94, 1.0), 0.30 * iceVis);
            col = mix(col, frozenInner, iceVis);
            col = mix(col, iceBodyCol, (0.24 + 0.44 * iceFres + topFrost * 0.52 + crystalBand) * iceVis);
            col = clamp(col + float3(1.0) * (iceSpec * 0.95 + crackMask * 0.90) * iceVis, 0.0, 1.0);
            edgeAA = max(edgeAA, iceEdgeAA * 0.90);
        } else {
            float3 pureIce = clamp(iceBodyCol + float3(1.0) * (iceSpec * 0.96 + crackMask * 0.92 + crystalBand * 0.8), 0.0, 1.0);
            float pureIceAlpha = (0.48 + 0.38 * iceFres + 0.28 * iceSpec + 0.38 * crackMask + topFrost * 0.32) * iceEdgeAA;
            col = pureIce;
            edgeAA = clamp(pureIceAlpha, 0.0, 0.95);
        }
    }

    float bgA = clamp(aura + glassShadow, 0.0, 1.0);
    float3 bgCol = mix(auraCol, float3(0.38, 0.50, 0.64), glassShadow / max(0.001, bgA));
    float3 premulBg = bgCol * bgA;
    float3 premulFg = col * edgeAA;
    float3 outPremul = premulFg + premulBg * (1.0 - edgeAA);
    float outA = edgeAA + bgA * (1.0 - edgeAA);
    return half4(half3(outPremul), half(outA));
}
"""

/**
 * Android 13+ AGSL RuntimeShader：真·3D 绒绒哑光磨砂雪球着色器（100% 零珠光、零塑料高光！）
 * 3 层 3D 球面粉雪噪点随 uRot 真实滚转 + 绒毛不平整雪粉外缘 + 纯哑光 Oren-Nayar 漫反射
 */
private const val SNOWBALL_MATTE_AGSL = """
uniform float2 uResolution;
uniform float uRot;
uniform float uSeed;
uniform float uAlpha;
uniform float3 uSnowBright;
uniform float3 uSnowBody;
uniform float3 uSnowMid;
uniform float3 uSnowShadow;
uniform float3 uHaloCol;
uniform float uIsDark;

float hash31(float3 p) {
    p = fract(p * 0.3183099 + float3(0.11, 0.17, 0.23));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float vnoise3(float3 p) {
    float3 i = floor(p);
    float3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash31(i + float3(0.0, 0.0, 0.0));
    float n100 = hash31(i + float3(1.0, 0.0, 0.0));
    float n010 = hash31(i + float3(0.0, 1.0, 0.0));
    float n110 = hash31(i + float3(1.0, 1.0, 0.0));
    float n001 = hash31(i + float3(0.0, 0.0, 1.0));
    float n101 = hash31(i + float3(1.0, 0.0, 1.0));
    float n011 = hash31(i + float3(0.0, 1.0, 1.0));
    float n111 = hash31(i + float3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    float nxy0 = mix(nx00, nx10, f.y);
    float nxy1 = mix(nx01, nx11, f.y);
    return mix(nxy0, nxy1, f.z);
}

half4 main(float2 fragCoord) {
    // 归一化坐标系，球体半径约 0.71（留足空间给毛绒绒雪边和极轻底影）
    float2 uv = float2(
        (fragCoord.x / max(1.0, uResolution.x)) * 2.0 - 1.0,
        1.0 - (fragCoord.y / max(1.0, uResolution.y)) * 2.0
    );
    float baseR = 0.71;
    float2 q = uv / baseR;
    float r = length(q);

    // 底部极轻柔和接触晕（让粉雪球在浅色气泡前有清晰边界，绝不生硬）
    float2 shUv = (uv - float2(0.0, -0.10)) / (baseR * 1.18);
    float shR = length(shUv);
    float haloA = smoothstep(1.05, 0.55, shR) * (uIsDark > 0.5 ? 0.22 : 0.22) * uAlpha;

    if (r > 1.24) {
        return half4(half3(uHaloCol * haloA), half(haloA));
    }

    // 球面 3D 向量（超出 1.0 的绒毛外缘用钳位 z=0 采样边缘绒毛）
    float2 qClamped = r > 0.99 ? (q / max(0.001, r)) * 0.99 : q;
    float z = sqrt(max(0.0, 1.0 - dot(qClamped, qClamped)));
    float3 nWorld = float3(qClamped.x, qClamped.y, z);

    // 随滚动角 uRot 顺时针绕 Z 轴真实滚转（+轻微 3D 俯仰角让滚动更有立体感）
    float ca = cos(uRot), sa = sin(uRot);
    float3 pr = float3(
        nWorld.x * ca - nWorld.y * sa,
        nWorld.x * sa + nWorld.y * ca,
        nWorld.z
    );
    float cy = cos(uRot * 0.28 + uSeed * 0.5), sy = sin(uRot * 0.28 + uSeed * 0.5);
    pr = float3(pr.x * cy + pr.z * sy, pr.y, -pr.x * sy + pr.z * cy);

    float3 seedOff = float3(uSeed * 3.1, uSeed * 1.9, uSeed * 2.7);
    // 3 层 3D 粉雪磨砂噪声：手搓大起伏 + 蓬松雪绒疙瘩 + 高频细砂雪粉
    float nCoarse = vnoise3(pr * 2.7 + seedOff);
    float nClump  = vnoise3(pr * 6.8 + seedOff * 1.7);
    float nPowder = vnoise3(pr * 16.5 + seedOff * 2.3);

    // 不平整绒毛外缘：轮廓有手搓微起伏 + 细密绒绒雪毛刺，彻底告别死板光滑圆球！
    float rimRough = (nCoarse - 0.5) * 0.14 + (nClump - 0.5) * 0.085 + (nPowder - 0.5) * 0.055;
    float edgeDist = r - (0.98 + rimRough);
    // 极柔和毛绒羽化边（带绒毛颗粒感，像棉绒/雪粉边缘）
    float fuzzyMask = smoothstep(0.085, -0.045, edgeDist);
    // 边缘外侧零星极细微绒雪絮
    float fuzzDots = smoothstep(0.11, 0.01, edgeDist) * smoothstep(0.62, 0.86, nPowder) * 0.52;
    float snowA = clamp(max(fuzzyMask, fuzzDots), 0.0, 1.0) * uAlpha;

    if (snowA <= 0.004) {
        return half4(half3(uHaloCol * haloA), half(haloA));
    }

    // 粗糙磨砂凹凸法线扰动（模拟压实不平整的雪坑和绒疙瘩）
    float3 nRough = normalize(nWorld + float3(
        (nClump - 0.5) * 0.55 + (nPowder - 0.5) * 0.32,
        (nCoarse - 0.5) * 0.50 + (nPowder - 0.5) * 0.30,
        0.0
    ));

    // 纯哑光绒面漫反射（0 镜面高光！0 珍珠暗环回亮！完全平缓粉雾质感）
    float3 L = normalize(float3(-0.34, 0.52, 0.78));
    float ndl = dot(nRough, L);
    // 宽平哑光过渡：不会在左上方烧出一个珍珠亮斑
    float diffuse = clamp(ndl * 0.48 + 0.54, 0.0, 1.0);
    // 底部与暗部柔和压暗（没有边缘回亮！）
    float bottomShade = smoothstep(-0.85, 0.35, nWorld.y);
    float lightFactor = clamp(diffuse * (0.76 + 0.24 * bottomShade), 0.0, 1.0);

    float3 col = mix(uSnowShadow, uSnowMid, smoothstep(0.16, 0.56, lightFactor));
    col = mix(col, uSnowBody, smoothstep(0.46, 0.86, lightFactor));

    // 颗粒级哑光绒雪明暗：微凸雪粒微微透出柔白雪粉，微凹雪坑微微显粉雾暗斑
    float grainBright = smoothstep(0.56, 0.90, nPowder * 0.65 + nClump * 0.35) * (0.35 + 0.65 * lightFactor);
    float grainDent   = smoothstep(0.44, 0.12, nClump * 0.65 + nPowder * 0.35);
    col = mix(col, uSnowBright, grainBright * 0.42);
    col = mix(col, uSnowShadow, grainDent * 0.38);

    // 极细微绒毛边缘蓬松感（同色微亮绒毛，不是光滑反光环！）
    float edgeFluff = smoothstep(-0.14, 0.04, edgeDist) * smoothstep(0.42, 0.80, nPowder) * 0.22;
    col = mix(col, uSnowBright, edgeFluff * (0.4 + 0.6 * bottomShade));

    // 合成底影 + 磨砂雪球（正确 Porter-Duff Over 预乘输出）
    float3 premulBg = uHaloCol * haloA;
    float3 premulFg = col * snowA;
    float3 outPremul = premulFg + premulBg * (1.0 - snowA);
    float outA = snowA + haloA * (1.0 - snowA);
    return half4(half3(outPremul), half(outA));
}
"""

private enum class PetClip {
    IDLE, SCOOT, CURIOUS_TYPING, PUSH_BALL, SNOWMAN, FROZEN,
    THINKING, STACK_TOWER, TOWER_TUMBLE, DONE_NOD, ANNOYED_THROW, GLASS_NUZZLE,
    SNOW_PUSH_MISCHIEF, SNOW_HIDE_PEEK, SNOWBALL_JUGGLE, SNOWBALL_KICK,
    BELLY_SLIDE, MOCHI_YAWN_NAP,
    CURIOUS_PONDER, SHEEPISH_FLINCH, HAPPY_WIGGLE, MYSTIC_DIVINE,
    PC_FIRE_WORK, FROZEN_SWEAT_DROP, COOL_SHADES, MUSIC_VIBE, CNY_SNOW_TEXT,
    XMAS_TREE_TOPPER, XMAS_GIFT_BOX, XMAS_SLED_DASH, XMAS_WREATH_PEEK,
    WORK_NOTES, WORK_CARRY, STAR_FLIP_HOP, STAR_CHASE_SPARK, STAR_BALLET_SPIN
}

private enum class SnowballMode { PUSHED, RESTING, STATIC, TUMBLING, FALLING }

private data class RimSnowball(
    var x: Float,
    var y: Float,
    var vxDp: Float = 0f,
    var vyDp: Float = 0f,
    var rDp: Float,
    var rot: Float = 0f,
    var alpha: Float = 1f,
    var mode: SnowballMode = SnowballMode.RESTING,
    var age: Float = 0f,
    var hasBug: Boolean = false,
    var below: RimSnowball? = null,
    val seed: Float = Random.nextFloat() * 6.28f
)

private data class TowerBall(var rDp: Float, val targetRDp: Float, val jitterDp: Float, val rot: Float)
private data class FlyingBugBall(val sx: Float, var sy: Float, val tx: Float, var ty: Float, var p: Float = 0f)
private data class SnowSplat(val x: Float, var y: Float, var t: Float = 0f, val rot: Float, var scale: Float = 0.5f)
private data class SprayParticle(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, val sizeDp: Float, var life: Float = 1f, val decay: Float = 1.65f)
private data class GlassSmudge(val x: Float, var y: Float, var t: Float = 0f)
private data class BreathPuff(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, var rDp: Float, var t: Float)
private data class IceShard3D(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, val sizeDp: Float, var rot: Float, val vrot: Float, var life: Float, var bounced: Boolean = false)
private data class MusicNoteItem(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, val kind: Int, val color: Color, val sizeDp: Float, var t: Float = 0f, val maxT: Float = 1.5f)
private data class WorkNoteItem(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, var rot: Float, val color: Color, var t: Float = 0f, val maxT: Float = 1.45f)
private data class PcSmoke(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, var rDp: Float, var t: Float = 0f, val isSteam: Boolean = false)
private data class PcSnowball(val sx: Float, var sy: Float, val tx: Float, var ty: Float, var p: Float = 0f)
private data class SweatDrop(var x: Float, var y: Float, var vxDp: Float = 0f, var vyDp: Float = 0f, var frozen: Float = 0f, var dropped: Boolean = false, var bounced: Boolean = false, var alpha: Float = 1f)
private data class CnySnowBall(val x: Float, var y: Float, val rDp: Float, val rot: Float, val revealAt: Float, val fallDelay: Float, val fallVxDp: Float)
private data class TreeOrnament(var x: Float, var y: Float, var vxDp: Float, var vyDp: Float, val rDp: Float, val color: Color, var life: Float = 1f)

private data class JuggleBall(
    var active: Boolean,
    var x: Float,
    var y: Float,
    var vxDp: Float,
    var vyDp: Float,
    val rDp: Float,
    var rot: Float,
    var hits: Int = 0,
    val targetHits: Int = 3
)

private data class SnowmanState(
    var active: Boolean = false,
    var x: Float = 0f,
    var side: Int = 1,
    var build: Float = 0f
)

private fun isChineseNewYearWindow(): Boolean {
    // 优先使用权威公历春节对照表（明确覆盖 2027-02-06 大年初一～2027-02-12 正月初七等未来十年，避免不同 ROM ICU 农历差异）
    val cnyFirstDay = mapOf(
        2026 to (2 to 17),
        2027 to (2 to 6),
        2028 to (1 to 26),
        2029 to (2 to 13),
        2030 to (2 to 3),
        2031 to (1 to 23),
        2032 to (2 to 11),
        2033 to (1 to 31),
        2034 to (2 to 19),
        2035 to (2 to 8)
    )
    val now = java.util.Calendar.getInstance()
    val year = now.get(java.util.Calendar.YEAR)
    val entry = cnyFirstDay[year]
    if (entry != null) {
        val start = java.util.Calendar.getInstance().apply {
            set(year, entry.first - 1, entry.second, 0, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val diffDays = ((now.timeInMillis - start.timeInMillis) / 86_400_000L).toInt()
        if (now.timeInMillis >= start.timeInMillis && diffDays in 0..6) return true
    }
    return try {
        val cal = ChineseCalendar()
        val month = cal.get(ChineseCalendar.MONTH) // 0 = 正月
        val day = cal.get(ChineseCalendar.DAY_OF_MONTH)
        val isLeap = cal.get(ChineseCalendar.IS_LEAP_MONTH)
        isLeap == 0 && month == 0 && day in 1..7
    } catch (_: Throwable) {
        false
    }
}

private fun clamp01(t: Float): Float = t.coerceIn(0f, 1f)
private fun smoothStep01(t: Float): Float { val c = clamp01(t); return c * c * (3f - 2f * c) }
private fun approach(cur: Float, target: Float, rate: Float, dt: Float): Float =
    cur + (target - cur) * (1f - exp(-rate * dt))
private fun randRange(a: Float, b: Float): Float = a + Random.nextFloat() * (b - a)
private fun bell(t: Float, a: Float, b: Float): Float =
    if (t <= a || t >= b) 0f else sin(((t - a) / (b - a)) * PI.toFloat())
private fun faceYaw(dir: Int, amt: Float): Float = -dir * amt
private fun leanRoll(dir: Int, amt: Float): Float = -dir * amt
private fun nodPitch(amt: Float): Float = -amt

/**
 * 3D QQ 糖小四角星完整状态机与物理引擎（1:1 复刻沙盒全部定案互动！）
 */
@Stable
class StarPetEngineState {
    companion object {
        const val STAR_RADIUS_DP = 19.0f
        const val GRAVITY_DP = 560f
    }

    var stateTime = 0f
    var x = -1f
    var y = -1f
    var vxDp = 0f
    var vyDp = 0f
    var wantVxDp = 0f
    var grounded = true

    // 连续缓动姿态
    var roll = -0.05f
    var yaw = 0f
    var pitch = 0f
    var puff = 0.03f
    var zoom = 1f
    var glassPress = 0f
    var frost = 0f
    var snowCoat = 0f
    var iceBlock = 0f
    var iceCrack = 0f
    var stretchBias = 0f
    var liftDp = 0f
    var ovRoll = 0f
    var ovYaw = 0f
    var ovPitch = 0f
    var ovLiftDp = 0f
    var squash = 0f
    var vSquash = 0f

    var headSnow = 0f
    var headSnowHold = 0f
    var bellySnow = 0f
    var faceSnow = 0f
    var icePokeHits = 0
    var freezeT = 0f
    var shakeT = -1f
    var annoyWarn = 0f

    var dragging = false
    var dragVxDp = 0f
    var dragVyDp = 0f
    private var lastInputTop = Float.NaN

    private var clip = PetClip.IDLE
    private var clipTime = 0f
    private var gazeYaw = 0f
    private var gazePitch = 0f
    private var gazeTimer = 2.0f
    private var wanderIn = 9.0f
    private var stepPhase = 0f
    private var moveTo = 0f
    private var moveDir = 1
    private var arrived = false

    private var pushBall: RimSnowball? = null
    private var pushGiveUpAt = 99f
    private var pushPhase = 0 // 0=push, 1=rest, 2=watch
    private var pushPhaseT = 0f

    private val tower = ArrayList<TowerBall>(6)
    private var towerX = 0f
    private var towerSide = 1
    private var towerNextAt = 0.9f
    private var towerLimit = 5
    private var towerWobble = 0f
    private var collapseAt = -1f
    private var tumbleDir = 1
    var workActive = false

    private var throwDir = 1
    private var throwTargetX = 0f
    private var throwTargetY = 0f
    private var thrown = false
    private var smudged = false
    private var curiousTilt = 0.1f
    private var curiousTiltTimer = 2f

    private var mischiefDir = 1
    private var mischiefPhase = 0 // 0=peek, 1=shove, 2=gloat
    private var mischiefT = 0f
    private var mischiefShoved = false
    private var mischiefPile = 0f

    private var hidePhase = 0 // 0=dig, 1=hidden, 2=pop
    private var hideT = 0f
    private var hideDepth = 0f

    private var juggleBall: JuggleBall? = null
    private var jugglePhase = 0 // 0=play, 1=bonked
    private var juggleT = 0f
    private var juggleBonkShake = false

    private var kickBall: RimSnowball? = null
    private var kickDir = 1
    private var kickPhase = 0 // 0=back, 1=aim, 2=charge, 3=pose
    private var kickT = 0f
    private var kickBackX = 0f

    private var slideDir = 1
    private var slidePhase = 0 // 0=back, 1=glide, 2=brake
    private var slideT = 0f
    private var slideEdgeX = 0f
    private var slideShook = false

    private var napT = 0f
    private var yawnPuffed = false
    private var sleepBubblePop = false

    private var moodDir = 1
    private var backspaceStreak = 0

    // 5 大神仙新状态
    private var pcSide = 1
    private var pcX = 0f
    private var pcT = 0f
    private var pcFire = 0f
    private var pcSmoke = 0f
    private var pcSuccess = 0f
    private var pcThrowsDone = 0
    private val pcSnowballs = ArrayList<PcSnowball>(4)

    private var sweatT = 0f
    private var sweatDrop: SweatDrop? = null
    private var shadesT = 0f
    private var musicT = 0f
    private var musicSpawnT = 0f
    private var cnyT = 0f
    private var cnyBalls: List<CnySnowBall> = emptyList()

    // 圣诞限定模式与真 3D 毛绒圣诞帽 3 轴布料弹簧状态
    var christmasMode = false
    private var prevVxDp = 0f
    private var prevVyDp = 0f
    private var prevEffYaw = 0f
    private var hatBlend = 0f
    private var hatPomAngle = 0.20f
    private var hatPomVel = 0f
    private var hatSwayY = 0f
    private var hatSwayVy = 0f
    private var hatSwayZ = 0f
    private var hatSwayVz = 0f
    private var xmasFirstShowScheduled = false

    // 圣诞剧场 1：我就是圣诞树顶星（v4.5 真·刚体重力倒立摆物理 + 零穿模 + 弹跳彩球 + 原地起身抖雪！）
    private var treeX = 0f
    private var treeSide = 1
    private var treeBuild = 0f
    private var treeLit = 0f
    private var treeTilt = 0f
    private var treeAngVel = 0f
    private var treeBounces = 0
    private var treeTumbleT = 0f
    private var treePhase = 0
    private var treeT = 0f
    private var treeStartX = 0f
    private var treeJumped = false
    private var treeFallSplashed = false
    private val treeOrnaments = ArrayList<TreeOrnament>(4)

    // 圣诞剧场 2：拆圣诞礼盒（75% 星尘糖果 / 25% 魔丸 bug 雪球糊脸）
    private var giftX = 0f
    private var giftSide = 1
    private var giftT = 0f
    private var giftOpened = false
    private var giftIsBug = false
    private var giftLidX = 0f
    private var giftLidY = 0f
    private var giftLidVx = 0f
    private var giftLidVy = 0f
    private var giftLidRot = 0f
    private var giftBugHit = false

    // 圣诞剧场 3：迷你雪橇漂移翻车
    private var sledDir = 1
    private var sledT = 0f
    private var sledPhase = 0 // 0=准备, 1=高速漂移, 2=悬崖急刹甩雪球
    private var sledBrakeX = 0f
    private var sledDumped = false

    // 圣诞剧场 4（v4.4 新增）：立体松枝红果花环钻洞（洞后探头 → 咕溜穿洞蹭晃花环 → 钻出踩框抖身！）
    private var wreathX = 0f
    private var wreathStartX = 0f
    private var wreathT = 0f
    private var wreathBuild = 0f
    private var wreathTilt = 0f
    private var wreathTiltV = 0f
    private var wreathSprinkled = false

    // v4.4 真 3D 柔和前倾弯曲状态
    private var bendFwd = 0f
    private var ptBendFwd = 0f

    // v4.3 思考多形态 + 干活多形态 + 全天候无雪互动状态
    private var thinkVariant = 0 // 0=12瓣Loading转圈圈, 1=灵感小灯泡, 2=离地悬浮星轨冥想
    private var thinkSwitchAt = 6.8f
    private var thinkBulbDingAt = 2.6f

    private var workNotesT = 0f
    private var workNoteSpawnT = 0f
    private val workNotes = ArrayList<WorkNoteItem>(14)

    private var workCarryDir = 1
    private var workCarryT = 0f
    private var workCarryHopPhase = 0f

    private var flipDir = 1
    private var flipT = 0f
    private var flipJumped = false
    private var flipLanded = false

    private var sparkX = 0f
    private var sparkY = 0f
    private var sparkTargetX = 0f
    private var sparkTargetY = 0f
    private var sparkT = 0f
    private var sparkCaught = false

    private var balletDir = 1
    private var balletT = 0f

    // 当前帧硬件 AGSL 磨砂雪球着色器引用（由 StarRimPetStage 注入）
    private var activeSnowballShader: Any? = null
    private var activeSnowballPaint: AndroidPaint? = null

    // 目标姿态临时变量
    private var ptRoll = -0.05f
    private var ptYaw = 0f
    private var ptPitch = 0f
    private var ptPuff = 0.03f
    private var ptZoom = 1f
    private var ptGlassPress = 0f
    private var ptFrost = 0f
    private var ptSnowCoat = 0f
    private var ptIceBlock = 0f
    private var ptStretchBias = 0f
    private var ptLiftDp = 0f
    private var ovRollT = 0f
    private var ovYawT = 0f
    private var ovPitchT = 0f
    private var ovLiftT = 0f
    private var rawRoll = 0f
    private var rawYaw = 0f
    private var rawLiftDp = 0f
    private var clipEase = 5f
    private var clipPuffEase = 3f

    private val snowman = SnowmanState()
    private val rimSnowballs = ArrayList<RimSnowball>(16)
    private val flyingBalls = ArrayList<FlyingBugBall>(4)
    private val splats = ArrayList<SnowSplat>(4)
    private val particles = ArrayList<SprayParticle>(48)
    private val glassSmudges = ArrayList<GlassSmudge>(4)
    private val breathPuffs = ArrayList<BreathPuff>(8)
    private val iceShards3D = ArrayList<IceShard3D>(20)
    private val musicNotes = ArrayList<MusicNoteItem>(24)
    private val pcSmokes = ArrayList<PcSmoke>(20)

    private val rapidPokeMs = ArrayList<Long>(8)
    private var lastTypingAt = -999f
    private var lastInteractionAt = 0f
    private var typingKeyCount = 0
    private var lastDraftText = ""
    private var lastMoodToken = ""
    private var lastMoodTrigAt = -999f
    private var latestInputText = ""

    private val moodRules: List<Pair<String, Pair<Regex, () -> PetClip>>> = listOf(
        "mystic" to (Regex("(奇门|八字|紫微|印占|星盘|起卦|卜卦|算一卦|排盘|运势|流年|大运|合盘)", RegexOption.IGNORE_CASE) to { PetClip.MYSTIC_DIVINE }),
        "critique" to (Regex("(不对|不行|不好|太怪|怪怪|奇怪|太黑|太丑|太假|生硬|穿模|看不出|鬼畜|无语|烦|讨厌|重做|改一下|还是有|bug|报错|坏了|笨|傻|qwq|呜呜)", RegexOption.IGNORE_CASE) to {
            val r = Random.nextFloat()
            when {
                r < 0.42f -> PetClip.FROZEN_SWEAT_DROP
                r < 0.72f -> PetClip.SHEEPISH_FLINCH
                else -> PetClip.SNOW_HIDE_PEEK
            }
        }),
        "happy" to (Regex("(哈哈|www|好耶|太棒|好看|好喜欢|喜欢|可爱|好萌|萌|厉害|绝了|不错|可以的|真好|牛|太美|棒|嘿嘿|贴贴|蹭蹭|抱抱|爱你|mua|!|！)", RegexOption.IGNORE_CASE) to {
            val r = Random.nextFloat()
            when {
                r < 0.30f -> PetClip.MUSIC_VIBE
                r < 0.56f -> PetClip.HAPPY_WIGGLE
                r < 0.80f -> PetClip.GLASS_NUZZLE
                else -> PetClip.COOL_SHADES
            }
        }),
        "question" to (Regex("(\\?|？|为什么|为啥|怎么|是不是|能不能|有没有|好不好|哪个|怎么办|帮我看|看看|分析|觉得呢|啥意思)", RegexOption.IGNORE_CASE) to { PetClip.CURIOUS_PONDER }),
        "cozy" to (Regex("(好累|累了|好困|困了|睡觉|想睡|晚安|午安|休息|躺|好饿|饿了|吃饭|喝水|胃|肚子|好冷|摸鱼)", RegexOption.IGNORE_CASE) to { PetClip.MOCHI_YAWN_NAP }),
        "work" to (Regex("(代码|文件|编译|打包|apk|发布|版本|模型|设置|开关|颜色|字体|圆角|阴影|按钮|输入框|页面|测试|修复|优化|接口|/compact|压缩)", RegexOption.IGNORE_CASE) to {
            if (Random.nextFloat() < 0.65f) PetClip.PUSH_BALL else PetClip.SNOW_PUSH_MISCHIEF
        })
    )

    private fun clampRimX(px: Float, rim: InputRimGeometry, marginDp: Float = 22f): Float {
        val m = marginDp * rim.density
        return px.coerceIn(rim.inputLeft + m, rim.inputRight - m)
    }

    private fun starSupportHeightPx(rollVal: Float, puffVal: Float, sy: Float, d: Float): Float {
        val maxProj = max(abs(cos(rollVal)), abs(sin(rollVal)))
        return STAR_RADIUS_DP * (0.935f - puffVal * 0.06f) * (0.82f + 0.18f * maxProj) * sy * d
    }

    private fun canShake(): Boolean =
        clip != PetClip.ANNOYED_THROW && clip != PetClip.GLASS_NUZZLE && clip != PetClip.TOWER_TUMBLE &&
            clip != PetClip.SNOW_HIDE_PEEK && clip != PetClip.SNOWBALL_JUGGLE && clip != PetClip.BELLY_SLIDE &&
            clip != PetClip.FROZEN && clip != PetClip.PC_FIRE_WORK && clip != PetClip.CNY_SNOW_TEXT &&
            clip != PetClip.XMAS_TREE_TOPPER && clip != PetClip.XMAS_SLED_DASH &&
            clip != PetClip.XMAS_WREATH_PEEK &&
            clip != PetClip.STAR_FLIP_HOP && clip != PetClip.STAR_BALLET_SPIN && !dragging

    fun tryCatchSnowFlake(fx: Float, fy: Float, d: Float): Boolean {
        if (dragging || shakeT >= 0f || clip == PetClip.FROZEN || iceBlock > 0.08f ||
            hatBlend > 0.45f ||
            clip == PetClip.TOWER_TUMBLE || clip == PetClip.BELLY_SLIDE ||
            clip == PetClip.PC_FIRE_WORK || clip == PetClip.CNY_SNOW_TEXT ||
            clip == PetClip.XMAS_TREE_TOPPER || clip == PetClip.XMAS_SLED_DASH ||
            clip == PetClip.XMAS_WREATH_PEEK ||
            clip == PetClip.STAR_FLIP_HOP || clip == PetClip.STAR_BALLET_SPIN
        ) return false
        val rPx = STAR_RADIUS_DP * d * zoom
        // 宽覆左右两肩与顶角区域：雪花先稳稳落进左右水平“小肩膀”，再慢慢沾满顶角与上半身！
        if (abs(fx - x) < rPx * 0.96f && fy > y - rPx * 0.92f && fy < y + rPx * 0.08f) {
            headSnow = min(1f, headSnow + 0.018f)
            return true
        }
        return false
    }

    private fun spawnSnowSpray(px: Float, py: Float, d: Float, count: Int = 6) {
        repeat(count) { i ->
            val side = if (i % 2 == 0) 1f else -1f
            particles.add(
                SprayParticle(
                    x = px + (Random.nextFloat() - 0.5f) * 10f * d,
                    y = py + (Random.nextFloat() - 0.5f) * 4f * d,
                    vxDp = side * (36f + Random.nextFloat() * 72f),
                    vyDp = -(30f + Random.nextFloat() * 66f),
                    sizeDp = 1.3f + Random.nextFloat() * 1.5f
                )
            )
        }
    }

    /** 滚动雪球在雪地上轧出并向后搓起的细微粉雪屑（磨砂摩擦感） */
    private fun spawnSnowGrit(px: Float, py: Float, rollDir: Float, d: Float, count: Int = 1) {
        if (particles.size > 44) return
        repeat(count) {
            particles.add(
                SprayParticle(
                    x = px + (Random.nextFloat() - 0.5f) * 3.5f * d,
                    y = py + (Random.nextFloat() - 0.5f) * 1.5f * d,
                    vxDp = -rollDir * (14f + Random.nextFloat() * 28f) + (Random.nextFloat() - 0.5f) * 12f,
                    vyDp = -(12f + Random.nextFloat() * 26f),
                    sizeDp = 0.85f + Random.nextFloat() * 0.75f,
                    life = 0.82f,
                    decay = 2.35f
                )
            )
        }
    }

    private fun spawn3DIceBurst(px: Float, py: Float, d: Float, count: Int = 12) {
        repeat(count) {
            val ang = -PI.toFloat() * (0.1f + 0.8f * Random.nextFloat())
            val spd = randRange(48f, 138f)
            iceShards3D.add(
                IceShard3D(
                    x = px + randRange(-10f, 10f) * d,
                    y = py + randRange(-10f, 8f) * d,
                    vxDp = cos(ang) * spd,
                    vyDp = sin(ang) * spd - 28f,
                    sizeDp = randRange(2.4f, 5.2f),
                    rot = randRange(0f, 6.28f),
                    vrot = randRange(-9f, 9f),
                    life = randRange(0.75f, 1.15f)
                )
            )
        }
    }

    private fun shatterIceBlockToClip(next: PetClip, rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        spawn3DIceBurst(x, y, rim.density, 14)
        iceBlock = 0f
        iceCrack = 0f
        icePokeHits = 0
        shakeT = 0f
        if (grounded) {
            vyDp = -105f
            vSquash -= 1.5f
        }
        goClip(next, rim, snow)
    }

    /**
     * 用户轻戳小四角星
     */
    fun onPoke(rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        if (!rim.valid) return
        lastInteractionAt = stateTime
        val d = rim.density

        if (clip == PetClip.FROZEN) {
            if (iceBlock < 0.35f) {
                shakeT = 0f
                goClip(PetClip.IDLE, rim, snow)
                return
            }
            icePokeHits++
            when (icePokeHits) {
                1 -> {
                    iceCrack = 0.48f
                    vSquash += 1.4f
                    spawn3DIceBurst(x, y - 4f * d, d, 4)
                }
                2 -> {
                    iceCrack = 1.0f
                    vSquash += 1.9f
                    spawn3DIceBurst(x, y - 4f * d, d, 6)
                }
                else -> shatterIceBlockToClip(PetClip.IDLE, rim, snow)
            }
            return
        }

        if (clip == PetClip.SNOW_HIDE_PEEK && hidePhase != 2) {
            hidePhase = 2
            hideT = 0.56f
            return
        }
        if (clip == PetClip.MOCHI_YAWN_NAP && napT in 1.35f..5.35f) {
            napT = 5.4f
            vSquash -= 1.4f
            return
        }
        if (clip == PetClip.ANNOYED_THROW || clip == PetClip.TOWER_TUMBLE) {
            vSquash += 1.2f
            return
        }

        val nowMs = System.currentTimeMillis()
        rapidPokeMs.add(nowMs)
        rapidPokeMs.removeAll { nowMs - it > 1600L }
        val n = rapidPokeMs.size

        if (n >= 5) {
            rapidPokeMs.clear()
            annoyWarn = 0f
            goClip(PetClip.ANNOYED_THROW, rim, snow)
            return
        }

        vSquash += 2.2f
        if (christmasMode) {
            // 戳它时真 3D 毛绒圣诞帽的软垂尾巴 + 小毛球啪一下 3D 甩动弹跳！
            hatPomVel += (if (Random.nextFloat() < 0.5f) -1f else 1f) * randRange(4.8f, 7.6f)
            hatSwayVy += randRange(3.2f, 5.4f)
            hatSwayVz += randRange(-3.0f, 3.0f)
        }
        when {
            n >= 3 -> annoyWarn = min(1f, annoyWarn + 0.45f)
            (headSnow > 0.3f || bellySnow > 0.3f || faceSnow > 0.3f) && shakeT < 0f -> shakeT = 0f
            (clip == PetClip.IDLE || clip == PetClip.CURIOUS_TYPING) && grounded -> {
                val dice = Random.nextFloat()
                when {
                    dice < 0.25f -> goClip(PetClip.GLASS_NUZZLE, rim, snow)
                    dice < 0.42f -> {
                        // 回归最萌轻戳手感：软糯 3D Q 弹 + 晃帽球 + 偶尔轻柔小弹一下，不再冷不丁大跳后空翻！
                        vyDp = -78f
                        vSquash -= 0.8f
                    }
                }
            }
        }
    }

    /**
     * 拖拽开始 / 移动 / 松手（支持把小四角星当保龄球去撞飞雪球/雪人！）
     */
    fun onDragStart() {
        dragging = true
        dragVxDp = 0f
        dragVyDp = 0f
        vSquash -= 0.8f
        lastInteractionAt = stateTime
    }

    fun onDragDelta(dxPx: Float, dyPx: Float, rim: InputRimGeometry) {
        if (!dragging || !rim.valid) return
        val d = rim.density
        val maxY = rim.inputTop - starSupportHeightPx(roll, puff, 1f, d)
        x = (x + dxPx).coerceIn(rim.inputLeft + 10f * d, rim.inputRight - 10f * d)
        y = (y + dyPx).coerceIn(80f * d, maxY)
        dragVxDp = dragVxDp * 0.5f + (dxPx / d) * 0.5f
        dragVyDp = dragVyDp * 0.5f + (dyPx / d) * 0.5f
    }

    fun onDragEnd(rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        if (!dragging) return
        dragging = false
        vxDp = (dragVxDp * 20f).coerceIn(-60f, 60f)
        vyDp = (dragVyDp * 25f).coerceIn(-120f, 80f)
        grounded = false
        if (clip != PetClip.IDLE) goClip(PetClip.IDLE, rim, snow)
    }

    /**
     * 实时接收输入框文本变化：驱动日常全语义情绪反应 + 删字摇头 + 打字陪伴
     */
    fun onInputTextChanged(newText: String, rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        val prev = lastDraftText
        lastDraftText = newText
        latestInputText = newText
        if (!rim.valid || dragging) return
        if (newText == prev) return

        lastTypingAt = stateTime
        lastInteractionAt = stateTime
        typingKeyCount++

        if (clip == PetClip.FROZEN) {
            shatterIceBlockToClip(PetClip.CURIOUS_TYPING, rim, snow)
            return
        }

        // 连续退格删字感知（你在纠结改主意）
        if (newText.length < prev.length) {
            backspaceStreak++
            if (backspaceStreak >= 4 && backspaceStreak % 4 == 0) {
                vSquash += 0.7f
                curiousTilt = -sign(if (curiousTilt == 0f) 1f else curiousTilt) * 0.24f
            }
        } else {
            backspaceStreak = 0
        }

        // 全日常聊天语义情绪感知（扫描尾部 16 字）
        if (newText.isNotEmpty() && newText.length > prev.length) {
            val tail = newText.takeLast(16)
            // 圣诞限定语义召唤：提到圣诞/圣诞树/花环/蝴蝶结/礼物/雪橇/鹿角立即开演！
            if (christmasMode && stateTime - lastMoodTrigAt >= 2.0f) {
                val xmasMatch = Regex("(圣诞树|花环|蝴蝶结|槲寄生|圣诞|平安夜|礼物|礼盒|盲盒|雪橇|圣诞帽|麋鹿|驯鹿|鹿角|merry|xmas|christmas|wreath)", RegexOption.IGNORE_CASE).find(tail)
                if (xmasMatch != null) {
                    val kw = xmasMatch.value.lowercase()
                    val tok = "xmas:$kw"
                    if (tok != lastMoodToken || stateTime - lastMoodTrigAt >= 4.5f) {
                        lastMoodToken = tok
                        lastMoodTrigAt = stateTime
                        val nextClip = when {
                            kw.contains("花环") || kw.contains("蝴蝶结") || kw.contains("槲寄生") || kw.contains("wreath") -> PetClip.XMAS_WREATH_PEEK
                            kw.contains("树") -> PetClip.XMAS_TREE_TOPPER
                            kw.contains("礼") || kw.contains("盲盒") -> PetClip.XMAS_GIFT_BOX
                            kw.contains("雪橇") -> PetClip.XMAS_SLED_DASH
                            kw.contains("鹿") -> {
                                // 鹿角专属戴在圆滚滚的 3D 小雪人头上，整体自然不突兀！
                                PetClip.SNOWMAN
                            }
                            kw.contains("帽") -> {
                                hatPomVel += 7.2f
                                hatSwayVy += 4.6f
                                hatSwayVz += 3.2f
                                PetClip.HAPPY_WIGGLE
                            }
                            else -> {
                                val r = Random.nextFloat()
                                when {
                                    r < 0.28f -> PetClip.XMAS_TREE_TOPPER
                                    r < 0.56f -> PetClip.XMAS_WREATH_PEEK
                                    r < 0.80f -> PetClip.XMAS_GIFT_BOX
                                    else -> PetClip.XMAS_SLED_DASH
                                }
                            }
                        }
                        goClip(nextClip, rim, snow)
                        return
                    }
                }
            }
            for ((id, rule) in moodRules) {
                val m = rule.first.find(tail)
                if (m != null) {
                    val tok = "$id:${m.value.lowercase()}"
                    if ((tok != lastMoodToken || stateTime - lastMoodTrigAt >= 5.0f) &&
                        stateTime - lastMoodTrigAt >= 2.2f
                    ) {
                        lastMoodToken = tok
                        lastMoodTrigAt = stateTime
                        goClip(rule.second(), rim, snow)
                        return
                    }
                }
            }
        }

        when {
            clip == PetClip.SNOW_HIDE_PEEK && hidePhase != 2 -> {
                hidePhase = 2
                hideT = 0.56f
            }
            clip == PetClip.IDLE || clip == PetClip.SCOOT -> {
                goClip(PetClip.CURIOUS_TYPING, rim, snow)
            }
            clip == PetClip.CURIOUS_TYPING && arrived && grounded -> {
                val d = rim.density
                if (typingKeyCount % 23 == 0) {
                    val dir = if (Random.nextFloat() < 0.5f) -1 else 1
                    vSquash += 1.0f
                    rimSnowballs.add(
                        RimSnowball(
                            x = x + dir * 12f * d,
                            y = rim.inputTop - 4f * d,
                            vxDp = dir * randRange(48f, 76f),
                            vyDp = -randRange(35f, 55f),
                            rDp = randRange(3.2f, 4.4f),
                            mode = SnowballMode.TUMBLING
                        )
                    )
                } else if (typingKeyCount % 11 == 0) {
                    vyDp = -60f
                    vSquash -= 0.6f
                }
            }
        }
    }

    private fun pickWorkClip(snow: SeasonalSnowFieldState?): PetClip {
        val hasSnow = snow != null && snow.totalSnow() > 20f
        val r = Random.nextFloat()
        return if (hasSnow) {
            when {
                r < 0.28f -> PetClip.STACK_TOWER
                r < 0.54f -> PetClip.PC_FIRE_WORK
                r < 0.78f -> PetClip.WORK_NOTES
                else -> PetClip.WORK_CARRY
            }
        } else {
            when {
                r < 0.36f -> PetClip.PC_FIRE_WORK
                r < 0.68f -> PetClip.WORK_NOTES
                else -> PetClip.WORK_CARRY
            }
        }
    }

    private fun isWorkingClip(c: PetClip): Boolean =
        c == PetClip.STACK_TOWER || c == PetClip.PC_FIRE_WORK || c == PetClip.WORK_NOTES || c == PetClip.WORK_CARRY

    /**
     * 对话运行态联动：3 种思考形态轮换 → 4 种干活状态（有雪/无雪智能分流！）→ 答完开心点头 / 吐槽水滴结冰
     */
    fun onSessionRunningChanged(
        isRunning: Boolean,
        isThinkingPhase: Boolean,
        latestReplyHint: String?,
        rim: InputRimGeometry,
        snow: SeasonalSnowFieldState?
    ) {
        if (!rim.valid) return
        lastInteractionAt = stateTime
        if (isRunning) {
            workActive = true
            if (clip == PetClip.FROZEN) {
                shatterIceBlockToClip(PetClip.THINKING, rim, snow)
            } else if (isThinkingPhase && clip != PetClip.THINKING && !isWorkingClip(clip)) {
                goClip(PetClip.THINKING, rim, snow)
            } else if (!isThinkingPhase && clip == PetClip.THINKING) {
                goClip(pickWorkClip(snow), rim, snow)
            }
        } else {
            val wasWorking = workActive
            workActive = false
            if (wasWorking) {
                val teaseReply = latestReplyHint != null && Regex("(哈哈|笑死|吐槽|无奈|坏了|bug|离谱|qwq)", RegexOption.IGNORE_CASE).containsMatchIn(latestReplyHint)
                if (teaseReply && Random.nextFloat() < 0.55f) {
                    goClip(PetClip.FROZEN_SWEAT_DROP, rim, snow)
                } else if (clip == PetClip.THINKING || isWorkingClip(clip)) {
                    goClip(PetClip.DONE_NOD, rim, snow)
                }
            }
        }
    }

    private fun goClip(next: PetClip, rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        val prev = clip
        val d = rim.density
        if (prev == PetClip.PUSH_BALL) {
            pushBall?.let { if (it.mode == SnowballMode.PUSHED) { it.mode = SnowballMode.RESTING; it.age = 0f } }
            pushBall = null
        }
        if (prev == PetClip.STACK_TOWER && next != PetClip.TOWER_TUMBLE) freezeTowerAsStatic(rim, snow)
        if (prev == PetClip.SNOWBALL_JUGGLE) {
            juggleBall?.let { jb ->
                if (jb.active) {
                    rimSnowballs.add(
                        RimSnowball(
                            x = jb.x, y = jb.y, vxDp = jb.vxDp, vyDp = jb.vyDp,
                            rDp = jb.rDp, rot = jb.rot, mode = SnowballMode.TUMBLING
                        )
                    )
                }
            }
            juggleBall = null
        }

        clip = next
        clipTime = 0f
        arrived = false
        stepPhase = 0f
        val center = rim.inputLeft + rim.span * 0.5f

        when (next) {
            PetClip.SCOOT -> {
                val delta = randRange(26f, 62f) * d * (if (Random.nextFloat() < 0.5f) -1f else 1f)
                moveTo = clampRimX(x + delta, rim)
                if (abs(moveTo - x) < 14f * d) moveTo = clampRimX(x - delta, rim)
                moveDir = if (moveTo >= x) 1 else -1
            }
            PetClip.CURIOUS_TYPING -> {
                val watchX = rim.inputLeft + rim.span * randRange(0.30f, 0.48f)
                moveTo = if (abs(watchX - x) > 16f * d) watchX else x
                moveDir = if (moveTo >= x) 1 else -1
                curiousTilt = 0.1f
                curiousTiltTimer = 1.8f
            }
            PetClip.PUSH_BALL -> {
                snow?.ensureRimSnow()
                val nearer = if (x > center) 1 else -1
                moveDir = if (Random.nextFloat() < 0.65f) nearer else -nearer
                val b = RimSnowball(
                    x = x + moveDir * (STAR_RADIUS_DP * 0.56f + 3f) * d,
                    y = rim.inputTop - 3f * d,
                    rDp = 2.6f,
                    mode = SnowballMode.PUSHED
                )
                pushBall = b
                rimSnowballs.add(b)
                pushGiveUpAt = if (Random.nextFloat() < 0.38f) randRange(2.6f, 4.4f) else 99f
                pushPhase = 0
                pushPhaseT = 0f
            }
            PetClip.SNOWMAN -> {
                val side = if (x > center) -1 else 1
                snowman.active = true
                snowman.side = side
                snowman.x = clampRimX(x + side * 30f * d, rim, 14f)
                snowman.build = 0f
            }
            PetClip.STACK_TOWER -> {
                val side = if (x > center) -1 else 1
                towerSide = side
                towerX = clampRimX(x + side * 27f * d, rim, 14f)
                tower.clear()
                towerNextAt = 0.9f
                towerLimit = 4 + if (Random.nextFloat() < 0.5f) 1 else 0
                towerWobble = 0f
                collapseAt = -1f
            }
            PetClip.TOWER_TUMBLE -> {
                vxDp = tumbleDir * 46f
                vyDp = -40f
            }
            PetClip.DONE_NOD -> {
                if (grounded) { vyDp = -105f; vSquash -= 1.2f }
            }
            PetClip.ANNOYED_THROW -> {
                var dir = if (Random.nextFloat() < 0.5f) -1 else 1
                var tx = x + dir * randRange(62f, 118f) * d
                if (tx < rim.inputLeft + 26f * d || tx > rim.inputRight - 26f * d) {
                    dir = -dir
                    tx = x + dir * randRange(62f, 118f) * d
                }
                throwTargetX = clampRimX(tx, rim, 26f)
                throwTargetY = rim.inputTop - randRange(32f, 58f) * d
                throwDir = if (throwTargetX >= x) 1 else -1
                thrown = false
            }
            PetClip.GLASS_NUZZLE -> smudged = false
            PetClip.SNOW_PUSH_MISCHIEF -> {
                snow?.ensureRimSnow()
                mischiefDir = if (x >= center) 1 else -1
                moveDir = mischiefDir
                moveTo = if (mischiefDir > 0) rim.inputRight - 18f * d else rim.inputLeft + 18f * d
                mischiefPhase = 0
                mischiefT = 0f
                mischiefShoved = false
                mischiefPile = 0f
            }
            PetClip.SNOW_HIDE_PEEK -> {
                snow?.let {
                    it.ensureRimSnow()
                    it.depositSnowAtNormX(((x - rim.inputLeft) / rim.span).coerceIn(0f, 1f), 2.2f)
                    it.relaxSnowBins(1)
                }
                hidePhase = 0
                hideT = 0f
            }
            PetClip.SNOWBALL_JUGGLE -> {
                snow?.ensureRimSnow()
                jugglePhase = 0
                juggleT = 0f
                juggleBonkShake = false
                juggleBall = JuggleBall(
                    active = true,
                    x = x + randRange(-2f, 2f) * d,
                    y = y - STAR_RADIUS_DP * 1.05f * d,
                    vxDp = randRange(-8f, 8f),
                    vyDp = -148f,
                    rDp = 6.0f,
                    rot = 0f,
                    targetHits = 3 + if (Random.nextFloat() < 0.5f) 1 else 0
                )
            }
            PetClip.SNOWBALL_KICK -> {
                snow?.ensureRimSnow()
                var target = rimSnowballs.firstOrNull {
                    (it.mode == SnowballMode.RESTING || (it.mode == SnowballMode.STATIC && it.below == null)) &&
                        it.x > rim.inputLeft + 26f * d && it.x < rim.inputRight - 26f * d
                }
                if (target == null) {
                    val dir = if (x > center) -1 else 1
                    val bx = clampRimX(x + dir * 18f * d, rim, 28f)
                    val sh = snow?.getDriftHeightPxAtX(bx, rim) ?: 0f
                    target = RimSnowball(x = bx, y = rim.inputTop - sh * 0.5f - 6.2f * d, rDp = 6.6f, mode = SnowballMode.RESTING)
                    rimSnowballs.add(target)
                    snow?.consumeSnowNear(bx, 1.4f, rim)
                }
                kickBall = target
                kickDir = if (target.x >= center) 1 else -1
                if (target.x - kickDir * 44f * d < rim.inputLeft + 18f * d) kickDir = -1
                if (target.x - kickDir * 44f * d > rim.inputRight - 18f * d) kickDir = 1
                kickBackX = clampRimX(target.x - kickDir * 42f * d, rim, 16f)
                kickPhase = 0
                kickT = 0f
            }
            PetClip.BELLY_SLIDE -> {
                snow?.ensureRimSnow()
                slideDir = if (x > center) -1 else 1
                slideEdgeX = if (slideDir > 0) rim.inputRight - 14f * d else rim.inputLeft + 14f * d
                slidePhase = 0
                slideT = 0f
                slideShook = false
            }
            PetClip.MOCHI_YAWN_NAP -> {
                napT = 0f; yawnPuffed = false; sleepBubblePop = false
            }
            PetClip.FROZEN -> {
                icePokeHits = 0; iceCrack = 0f; freezeT = 0f
                headSnow = 0f; bellySnow = 0f; faceSnow = 0f; snowCoat = 0f; iceBlock = 0f
            }
            PetClip.PC_FIRE_WORK -> {
                val side = if (x > center) -1 else 1
                pcSide = side
                pcX = clampRimX(x + side * 38f * d, rim, 24f)
                pcT = 0f; pcFire = 0f; pcSmoke = 0f; pcSuccess = 0f; pcThrowsDone = 0
                pcSnowballs.clear()
            }
            PetClip.FROZEN_SWEAT_DROP -> {
                sweatT = 0f
                sweatDrop = SweatDrop(x = x + 11.5f * d, y = y - 10f * d)
            }
            PetClip.COOL_SHADES -> shadesT = 0f
            PetClip.MUSIC_VIBE -> { musicT = 0f; musicSpawnT = 0f }
            PetClip.CNY_SNOW_TEXT -> {
                cnyT = 0f
                cnyBalls = build3DSnowballGreeting("新年快乐", rim)
                snow?.ensureRimSnow()
            }
            PetClip.XMAS_TREE_TOPPER -> {
                snow?.ensureRimSnow()
                val side = if (x > center) -1 else 1
                treeSide = side
                // 圣诞树长在稍远处（~54dp），让小星冲刺跑过去并透视变小坐上树尖更有电影感！
                treeX = clampRimX(x + side * 54f * d, rim, 28f)
                treeStartX = x
                treeBuild = 0f
                treeLit = 0f
                treeTilt = 0f
                treeAngVel = 0f
                treeBounces = 0
                treeTumbleT = 0f
                treePhase = 0
                treeT = 0f
                treeJumped = false
                treeFallSplashed = false
                treeOrnaments.clear()
            }
            PetClip.XMAS_GIFT_BOX -> {
                snow?.ensureRimSnow()
                val side = if (x > center) -1 else 1
                giftSide = side
                giftX = clampRimX(x + side * 28f * d, rim, 24f)
                giftT = 0f
                giftOpened = false
                giftIsBug = Random.nextFloat() < 0.26f
                giftLidX = giftX
                giftLidY = rim.inputTop - 16f * d
                giftLidVx = 0f
                giftLidVy = 0f
                giftLidRot = 0f
                giftBugHit = false
            }
            PetClip.XMAS_SLED_DASH -> {
                snow?.ensureRimSnow()
                sledDir = if (x > center) -1 else 1
                sledBrakeX = if (sledDir > 0) rim.inputRight - 22f * d else rim.inputLeft + 22f * d
                sledT = 0f
                sledPhase = 0
                sledDumped = false
            }
            PetClip.XMAS_WREATH_PEEK -> {
                wreathStartX = x
                wreathX = clampRimX(x, rim, 42f)
                wreathT = 0f
                wreathBuild = 0f
                wreathTilt = 0f
                wreathTiltV = 0f
                wreathSprinkled = false
            }
            PetClip.CURIOUS_PONDER, PetClip.SHEEPISH_FLINCH, PetClip.HAPPY_WIGGLE, PetClip.MYSTIC_DIVINE -> {
                moodDir = if (Random.nextFloat() < 0.5f) -1 else 1
                if (next == PetClip.HAPPY_WIGGLE && grounded) { vyDp = -105f; vSquash -= 1.2f }
            }
            PetClip.THINKING -> {
                thinkVariant = (thinkVariant + 1 + Random.nextInt(2)) % 3
                thinkSwitchAt = randRange(5.8f, 8.2f)
                thinkBulbDingAt = 2.4f
            }
            PetClip.WORK_NOTES -> {
                workNotesT = 0f
                workNoteSpawnT = 0.25f
                moodDir = if (Random.nextFloat() < 0.5f) -1 else 1
            }
            PetClip.WORK_CARRY -> {
                workCarryT = 0f
                workCarryHopPhase = 0f
                workCarryDir = if (x > center) -1 else 1
                moveTo = if (workCarryDir > 0) rim.inputRight - 28f * d else rim.inputLeft + 28f * d
            }
            PetClip.STAR_FLIP_HOP -> {
                flipDir = if (Random.nextFloat() < 0.5f) -1 else 1
                flipT = 0f
                flipJumped = false
                flipLanded = false
            }
            PetClip.STAR_CHASE_SPARK -> {
                sparkT = 0f
                sparkCaught = false
                val startSide = if (x > center) -1 else 1
                sparkX = clampRimX(x + startSide * 44f * d, rim, 22f)
                sparkY = rim.inputTop - randRange(24f, 36f) * d
                sparkTargetX = clampRimX(x - startSide * 42f * d, rim, 22f)
                sparkTargetY = rim.inputTop - randRange(20f, 38f) * d
            }
            PetClip.STAR_BALLET_SPIN -> {
                balletDir = if (Random.nextFloat() < 0.5f) -1 else 1
                balletT = 0f
            }
            PetClip.IDLE -> Unit
        }
    }

    private fun waddleStep(dir: Int, peakSpeedDp: Float, dt: Float, cadence: Float = 1.9f): Boolean {
        val prev = stepPhase
        stepPhase += dt * cadence
        val c = stepPhase % 1f
        val s = sin(c * PI.toFloat())
        wantVxDp = dir * peakSpeedDp * s * s
        val side = if (floor(stepPhase).toInt() % 2 == 0) 1 else -1
        ovRollT += side * 0.065f * s
        ovLiftT += 1.4f * s
        val stepDone = floor(stepPhase) != floor(prev)
        if (stepDone) vSquash += 0.9f
        return stepDone
    }

    private fun towerLayout(rim: InputRimGeometry, snow: SeasonalSnowFieldState?): List<Triple<Float, Float, TowerBall>> {
        val d = rim.density
        val sh = snow?.getDriftHeightPxAtX(towerX, rim) ?: 0f
        val base = rim.inputTop - sh * 0.5f
        val out = ArrayList<Triple<Float, Float, TowerBall>>(tower.size)
        for (i in tower.indices) {
            val b = tower[i]
            val rPx = b.rDp * d
            val cy = if (i == 0) base - rPx * 0.9f else out[i - 1].second - (out[i - 1].third.rDp * d + rPx) * 0.86f
            val hgt = base - cy
            out.add(Triple(towerX + b.jitterDp * d + sin(towerWobble) * hgt, cy, b))
        }
        return out
    }

    private fun freezeTowerAsStatic(rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        val lay = towerLayout(rim, snow)
        var below: RimSnowball? = null
        for ((bx, by, tb) in lay) {
            val ball = RimSnowball(x = bx, y = by, rDp = tb.rDp, rot = tb.rot, mode = SnowballMode.STATIC, below = below)
            rimSnowballs.add(ball)
            below = ball
        }
        tower.clear()
    }

    private fun collapseTower(rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        val lay = towerLayout(rim, snow)
        val d = rim.density
        val s = towerSide
        for (i in lay.indices) {
            val (bx, by, tb) = lay[i]
            val towardStar = if (i == 0) (if (Random.nextFloat() < 0.5f) -s else s) else -s
            rimSnowballs.add(
                RimSnowball(
                    x = bx, y = by, rDp = tb.rDp, rot = tb.rot,
                    vxDp = towardStar * randRange(22f, 48f) * (0.7f + i * 0.45f),
                    vyDp = -randRange(10f, 50f) - i * 14f,
                    mode = SnowballMode.TUMBLING
                )
            )
        }
        spawnSnowSpray(towerX, rim.inputTop - 18f * d, d, 8)
        headSnow = min(1f, headSnow + 0.42f)
        tower.clear()
    }

    fun step(dt: Float, rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        if (!rim.valid) return
        val d = rim.density
        // 键盘顶起 / 收起或输入框增高时，让四角星本体、雪球与全部粒子紧贴新顶边同步平移
        if (!lastInputTop.isNaN()) {
            val dy = rim.inputTop - lastInputTop
            if (abs(dy) > 0.5f) {
                if (y >= 0f) y += dy
                for (b in rimSnowballs) b.y += dy
                juggleBall?.let { it.y += dy }
                sweatDrop?.let { it.y += dy }
                for (p in particles) p.y += dy
                for (bp in breathPuffs) bp.y += dy
                for (sh in iceShards3D) sh.y += dy
                for (mn in musicNotes) mn.y += dy
                for (sm in pcSmokes) sm.y += dy
                for (ps in pcSnowballs) { ps.sy += dy; ps.ty += dy }
                for (fb in flyingBalls) { fb.sy += dy; fb.ty += dy }
                for (sp in splats) sp.y += dy
                for (gs in glassSmudges) gs.y += dy
                if (cnyBalls.isNotEmpty()) {
                    for (cb in cnyBalls) cb.y += dy
                }
                for (orn in treeOrnaments) orn.y += dy
                giftLidY += dy
            }
        }
        lastInputTop = rim.inputTop

        if (christmasMode && !xmasFirstShowScheduled) {
            xmasFirstShowScheduled = true
            wanderIn = min(wanderIn, 4.6f)
        }

        if (x < 0f) {
            x = rim.inputLeft + rim.span * 0.72f
        }
        stateTime += dt
        clipTime += dt
        ovRollT = 0f; ovYawT = 0f; ovPitchT = 0f; ovLiftT = 0f
        rawRoll = 0f; rawYaw = 0f; rawLiftDp = 0f

        if (dragging) {
            ptRoll = leanRoll(sign(dragVxDp).toInt().let { if (it == 0) 1 else it }, min(0.28f, abs(dragVxDp) * 0.03f)).coerceIn(-0.28f, 0.28f)
            ptYaw = faceYaw(sign(dragVxDp).toInt().let { if (it == 0) 1 else it }, min(0.35f, abs(dragVxDp) * 0.04f))
            ptPitch = 0f; ptPuff = 0.08f; ptZoom = 1f; ptGlassPress = 0f
            ptFrost = 0f; ptSnowCoat = 0f; ptIceBlock = 0f; ptStretchBias = 0f; ptLiftDp = 0f
            clipEase = 8f; clipPuffEase = 6f
            dragVxDp *= 0.85f
        } else {
            updateClip(dt, rim, snow)
        }

        if (annoyWarn > 0f) {
            annoyWarn = max(0f, annoyWarn - dt * 0.7f)
            ptPuff += 0.16f * annoyWarn
            rawYaw += 0.03f * sin(stateTime * 47f) * annoyWarn
        }

        updateShake(dt, d)
        if ((headSnow > 0.5f || bellySnow > 0.5f || faceSnow > 0.5f) && shakeT < 0f && canShake()) {
            headSnowHold += dt
            if (headSnowHold > 2.4f) { shakeT = 0f; headSnowHold = 0f }
        } else if (headSnow <= 0.5f && bellySnow <= 0.5f && faceSnow <= 0.5f) {
            headSnowHold = 0f
        }

        // 连续姿态缓动
        roll = approach(roll, ptRoll, clipEase, dt)
        yaw = approach(yaw, ptYaw, clipEase, dt)
        pitch = approach(pitch, ptPitch, clipEase, dt)
        puff = approach(puff, ptPuff, clipPuffEase, dt)
        zoom = approach(zoom, ptZoom, 6f, dt)
        glassPress = approach(glassPress, ptGlassPress, 8f, dt)
        liftDp = approach(liftDp, ptLiftDp, clipEase, dt)
        stretchBias = approach(stretchBias, ptStretchBias, 6.5f, dt)
        frost = approach(frost, ptFrost, if (ptFrost > frost) 0.45f else 2.2f, dt)
        snowCoat = approach(snowCoat, ptSnowCoat, if (ptSnowCoat > snowCoat) 3.2f else 4.5f, dt)
        iceBlock = approach(iceBlock, ptIceBlock, if (ptIceBlock > iceBlock) 2.4f else 9.0f, dt)
        if (ptIceBlock < 0.05f) iceCrack = approach(iceCrack, 0f, 8f, dt)
        ovRoll = approach(ovRoll, ovRollT, 16f, dt)
        ovYaw = approach(ovYaw, ovYawT, 16f, dt)
        ovPitch = approach(ovPitch, ovPitchT, 16f, dt)
        ovLiftDp = approach(ovLiftDp, ovLiftT, 16f, dt)
        bendFwd = approach(bendFwd, ptBendFwd, 7.5f, dt)

        val acc = -150f * squash - 10f * vSquash
        vSquash += acc * dt
        squash = (squash + vSquash * dt).coerceIn(-0.30f, 0.34f)

        if (!dragging) {
            vxDp = approach(vxDp, wantVxDp, if (grounded) 10f else 1.5f, dt)
            vyDp += GRAVITY_DP * dt
            x += vxDp * dt * d
            y += vyDp * dt * d
            val minX = rim.inputLeft + 10f * d
            val maxX = rim.inputRight - 10f * d
            if (x < minX) { x = minX; if (vxDp < 0f) vxDp = 0f }
            if (x > maxX) { x = maxX; if (vxDp > 0f) vxDp = 0f }

            val localSnowPx = snow?.getDriftHeightPxAtX(x, rim) ?: 0f
            val sxCur = max(0.68f, 1f + squash + stretchBias)
            val syCur = 1f / sxCur
            val groundY = rim.inputTop - 0.5f * d - localSnowPx * 0.22f -
                starSupportHeightPx(roll, puff, syCur * zoom, d) - (liftDp + ovLiftDp + rawLiftDp) * d
            if (y < 0f) { y = groundY; vyDp = 0f }
            if (y >= groundY) {
                if (!grounded && vyDp > 90f) vSquash += min(2.4f, vyDp * 0.012f)
                y = groundY
                vyDp = 0f
                grounded = true
                snow?.pressFootprintAt(x, rim)
            } else {
                grounded = false
            }
        }

        // 推进真 3D 毛绒圣诞帽的平滑显隐与 3 轴柔软布料物理弹簧（X 甩尾 / Y 跳跃回弹 / Z 摇头立体摆动！）
        val wantHat = christmasMode &&
            iceBlock < 0.08f && snowCoat < 0.25f && hideDepth < 0.15f &&
            clip != PetClip.COOL_SHADES && clip != PetClip.BELLY_SLIDE &&
            clip != PetClip.WORK_CARRY &&
            !(clip == PetClip.XMAS_WREATH_PEEK && wreathT < 2.65f)
        hatBlend = approach(hatBlend, if (wantHat) 1f else 0f, 6.5f, dt)

        val effRollNow = roll + ovRoll + rawRoll
        val effYawNow = yaw + ovYaw + rawYaw
        val accelX = (vxDp - prevVxDp) / max(0.008f, dt)
        val accelY = (vyDp - prevVyDp) / max(0.008f, dt)
        val yawRate = (effYawNow - prevEffYaw) / max(0.008f, dt)
        prevVxDp = vxDp
        prevVyDp = vyDp
        prevEffYaw = effYawNow

        val idleBreath = 0.055f * sin(stateTime * 1.9f)
        val pomTargetX = (idleBreath - effRollNow * 0.65f - vxDp * 0.0065f).coerceIn(-0.72f, 0.72f)
        val pomImpX = (-accelX * 0.0014f).coerceIn(-8f, 8f)
        val pomAccX = -32f * (hatPomAngle - pomTargetX) - 5.2f * hatPomVel + pomImpX
        hatPomVel = (hatPomVel + pomAccX * dt).coerceIn(-10f, 10f)
        hatPomAngle = (hatPomAngle + hatPomVel * dt).coerceIn(-0.85f, 0.85f)

        val pomTargetY = (0.04f * cos(stateTime * 2.2f) + vyDp * 0.0022f - squash * 0.35f).coerceIn(-0.55f, 0.60f)
        val pomImpY = (accelY * 0.0010f).coerceIn(-7f, 7f)
        val pomAccY = -36f * (hatSwayY - pomTargetY) - 5.4f * hatSwayVy + pomImpY
        hatSwayVy = (hatSwayVy + pomAccY * dt).coerceIn(-9f, 9f)
        hatSwayY = (hatSwayY + hatSwayVy * dt).coerceIn(-0.72f, 0.72f)

        val pomTargetZ = (0.045f * sin(stateTime * 1.5f + 0.8f) + (pitch + ovPitch) * 0.45f).coerceIn(-0.50f, 0.50f)
        val pomImpZ = (-yawRate * 1.8f).coerceIn(-7f, 7f)
        val pomAccZ = -30f * (hatSwayZ - pomTargetZ) - 5.0f * hatSwayVz + pomImpZ
        hatSwayVz = (hatSwayVz + pomAccZ * dt).coerceIn(-8f, 8f)
        hatSwayZ = (hatSwayZ + hatSwayVz * dt).coerceIn(-0.62f, 0.62f)

        // 更新持久雪球与碰撞
        updateRimSnowballs(dt, rim, snow)
        // 更新辅助粒子/道具
        updateAuxEffects(dt, rim)
    }

    private fun updateShake(dt: Float, d: Float) {
        if (shakeT < 0f) return
        shakeT += dt
        val t = shakeT
        when {
            t < 0.22f -> {
                val k = smoothStep01(t / 0.22f)
                rawLiftDp -= 1.4f * k
                ptPuff += 0.06f * k
            }
            t < 0.78f -> {
                val u = (t - 0.22f) / 0.56f
                val env = sin(u * PI.toFloat()).pow(0.7f)
                rawYaw += 0.42f * sin((t - 0.22f) * 36f) * env
                rawRoll += 0.09f * sin((t - 0.22f) * 36f + 1.2f) * env
                rawLiftDp -= 1.4f * (1f - u)
                if (headSnow > 0.01f) {
                    headSnow = max(0f, headSnow - dt * 2.4f)
                    if (Random.nextFloat() < 0.75f) spawnSnowSpray(x + randRange(-9f, 9f) * d, y - STAR_RADIUS_DP * 0.55f * d, d, 1)
                }
                if (bellySnow > 0.01f) {
                    bellySnow = max(0f, bellySnow - dt * 2.4f)
                    if (Random.nextFloat() < 0.75f) spawnSnowSpray(x + randRange(-8f, 8f) * d, y + STAR_RADIUS_DP * 0.15f * d, d, 1)
                }
                if (faceSnow > 0.01f) {
                    faceSnow = max(0f, faceSnow - dt * 2.4f)
                    if (Random.nextFloat() < 0.80f) spawnSnowSpray(x + randRange(-8f, 8f) * d, y + randRange(-6f, 6f) * d, d, 1)
                }
                if (snowCoat > 0.01f && clip != PetClip.FROZEN) {
                    snowCoat = max(0f, snowCoat - dt * 2.5f)
                    if (Random.nextFloat() < 0.85f) spawnSnowSpray(x + randRange(-10f, 10f) * d, y + randRange(-10f, 6f) * d, d, 1)
                }
                frost = max(0f, frost - dt * 1.5f)
            }
            t >= 1.0f -> {
                shakeT = -1f
                headSnow = 0f
                bellySnow = 0f
                faceSnow = 0f
                if (clip != PetClip.FROZEN) snowCoat = 0f
                vSquash += 1.0f
            }
        }
        wantVxDp *= 0.2f
    }

    private fun updateClip(dt: Float, rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        val d = rim.density
        val t = clipTime
        ptRoll = -0.05f; ptYaw = 0f; ptPitch = 0f
        ptPuff = 0.03f + 0.016f * sin(stateTime * 1.2f)
        ptZoom = 1f; ptGlassPress = 0f; ptFrost = 0f; ptSnowCoat = 0f
        ptIceBlock = 0f; ptStretchBias = 0f; ptLiftDp = 0f; ptBendFwd = 0f
        clipEase = 5f; clipPuffEase = 3f
        wantVxDp = 0f

        when (clip) {
            PetClip.IDLE -> {
                gazeTimer -= dt
                if (gazeTimer <= 0f) {
                    gazeYaw = randRange(-0.30f, 0.30f)
                    gazePitch = randRange(-0.08f, 0.10f)
                    gazeTimer = randRange(2.4f, 5.5f)
                }
                ptYaw = gazeYaw
                ptPitch = gazePitch
                ptRoll = -0.05f + 0.03f * sin(stateTime * 0.5f)
                clipEase = 2.6f
                wanderIn -= dt
                if (wanderIn <= 0f && grounded && shakeT < 0f) {
                    wanderIn = randRange(9f, 15f)
                    val restingCount = rimSnowballs.count { it.mode == SnowballMode.RESTING || it.mode == SnowballMode.STATIC }
                    val hasSnow = snow != null
                    val snowTotal = snow?.totalSnow() ?: 0f
                    val r = Random.nextFloat()
                    when {
                        christmasMode && Random.nextFloat() < 0.45f -> {
                            val xr = Random.nextFloat()
                            when {
                                xr < 0.28f -> goClip(PetClip.XMAS_TREE_TOPPER, rim, snow)
                                xr < 0.56f -> goClip(PetClip.XMAS_WREATH_PEEK, rim, snow)
                                xr < 0.80f -> goClip(PetClip.XMAS_GIFT_BOX, rim, snow)
                                else -> goClip(PetClip.XMAS_SLED_DASH, rim, snow)
                            }
                        }
                        hasSnow && isChineseNewYearWindow() && Random.nextFloat() < 0.30f -> goClip(PetClip.CNY_SNOW_TEXT, rim, snow)
                        !hasSnow -> {
                            // 关掉飘雪时的全天候无雪互动库：一样活蹦乱跳超有个性！
                            when {
                                r < 0.20f -> goClip(PetClip.STAR_CHASE_SPARK, rim, snow)
                                r < 0.38f -> goClip(PetClip.STAR_BALLET_SPIN, rim, snow)
                                r < 0.54f -> goClip(PetClip.MUSIC_VIBE, rim, snow)
                                r < 0.68f -> goClip(PetClip.COOL_SHADES, rim, snow)
                                r < 0.80f -> goClip(PetClip.MOCHI_YAWN_NAP, rim, snow)
                                r < 0.89f -> goClip(PetClip.GLASS_NUZZLE, rim, snow)
                                r < 0.94f -> goClip(PetClip.STAR_FLIP_HOP, rim, snow)
                                else -> goClip(PetClip.SCOOT, rim, snow)
                            }
                        }
                        restingCount >= 3 && r < 0.48f -> goClip(if (Random.nextFloat() < 0.65f) PetClip.SNOWBALL_KICK else PetClip.SNOW_PUSH_MISCHIEF, rim, snow)
                        !snowman.active && r < 0.08f -> goClip(PetClip.SNOWMAN, rim, snow)
                        r < 0.17f && snowTotal > 30f -> goClip(PetClip.PUSH_BALL, rim, snow)
                        r < 0.26f && snowTotal > 30f -> goClip(PetClip.SNOW_PUSH_MISCHIEF, rim, snow)
                        r < 0.35f -> goClip(PetClip.SNOW_HIDE_PEEK, rim, snow)
                        r < 0.44f -> goClip(PetClip.SNOWBALL_JUGGLE, rim, snow)
                        r < 0.53f -> goClip(PetClip.SNOWBALL_KICK, rim, snow)
                        r < 0.62f && snowTotal > 28f -> goClip(PetClip.BELLY_SLIDE, rim, snow)
                        r < 0.70f -> goClip(PetClip.STAR_CHASE_SPARK, rim, snow)
                        r < 0.77f -> goClip(PetClip.STAR_BALLET_SPIN, rim, snow)
                        r < 0.84f -> goClip(PetClip.MOCHI_YAWN_NAP, rim, snow)
                        r < 0.91f -> goClip(PetClip.COOL_SHADES, rim, snow)
                        r < 0.97f -> goClip(PetClip.MUSIC_VIBE, rim, snow)
                        else -> goClip(PetClip.SCOOT, rim, snow)
                    }
                } else if (stateTime - lastInteractionAt > 75f) {
                    goClip(PetClip.FROZEN, rim, snow)
                }
            }
            PetClip.SCOOT -> {
                ptYaw = faceYaw(moveDir, 0.24f)
                ptRoll = -0.05f + leanRoll(moveDir, 0.03f)
                clipEase = 4f
                val done = waddleStep(moveDir, 30f, dt)
                val atEdge = (moveDir < 0 && x <= rim.inputLeft + 26f * d) || (moveDir > 0 && x >= rim.inputRight - 26f * d)
                if (done && (abs(moveTo - x) < 6f * d || atEdge || t > 6f)) goClip(PetClip.IDLE, rim, snow)
            }
            PetClip.CURIOUS_TYPING -> {
                if (!arrived && abs(moveTo - x) > 5f * d) {
                    ptYaw = faceYaw(moveDir, 0.24f)
                    clipEase = 4f
                    val done = waddleStep(moveDir, 34f, dt)
                    if ((done && abs(moveTo - x) < 7f * d) || t > 5f) arrived = true
                } else {
                    arrived = true
                    val idleSinceKey = stateTime - lastTypingAt
                    curiousTiltTimer -= dt
                    if (curiousTiltTimer <= 0f) {
                        curiousTilt = -sign(if (curiousTilt == 0f) 1f else curiousTilt) * randRange(0.08f, 0.16f)
                        curiousTiltTimer = randRange(1.5f, 2.6f)
                    }
                    if (latestInputText.isNotBlank() && idleSinceKey > 2.2f) {
                        ptYaw = 0.04f * sin(stateTime * 1.8f)
                        ptPitch = nodPitch(-0.08f)
                        ptRoll = curiousTilt * 1.3f
                        ptPuff = 0.08f
                    } else {
                        ptYaw = faceYaw(-1, 0.22f)
                        ptPitch = nodPitch(0.18f)
                        ptRoll = curiousTilt
                        ptPuff = 0.05f + 0.012f * sin(stateTime * 1.6f)
                        if (latestInputText.length > 28) ovPitchT += nodPitch(0.08f) * max(0f, sin(stateTime * 5.2f))
                    }
                    clipEase = 2.8f
                }
                if (arrived && stateTime - lastTypingAt > 5.2f) goClip(PetClip.IDLE, rim, snow)
            }
            PetClip.PUSH_BALL -> {
                val b = pushBall
                when (pushPhase) {
                    0 -> {
                        ptYaw = faceYaw(moveDir, 0.26f); ptRoll = leanRoll(moveDir, 0.12f); ptPitch = nodPitch(0.08f); ptPuff = 0.06f
                        clipEase = 4f
                        val done = waddleStep(moveDir, 22f, dt, 1.6f)
                        if (b != null && b.mode == SnowballMode.FALLING) { pushPhase = 2; pushPhaseT = 0f }
                        else if (done && t > pushGiveUpAt) { pushPhase = 1; pushPhaseT = 0f }
                    }
                    1 -> {
                        pushPhaseT += dt
                        ptYaw = faceYaw(moveDir, 0.18f); ptRoll = leanRoll(moveDir, 0.20f); ptPitch = nodPitch(0.06f)
                        ptPuff = 0.05f + 0.03f * sin(pushPhaseT * 2.2f); clipEase = 2.5f
                        if (pushPhaseT > 2.6f) goClip(PetClip.IDLE, rim, snow)
                    }
                    else -> {
                        pushPhaseT += dt
                        ptYaw = faceYaw(moveDir, 0.42f); ptPitch = nodPitch(0.28f); ptRoll = leanRoll(moveDir, 0.10f); clipEase = 4f
                        if (pushPhaseT > 0.9f && pushPhaseT - dt <= 0.9f) vSquash += 1.1f
                        if (pushPhaseT > 1.7f) goClip(PetClip.IDLE, rim, snow)
                    }
                }
            }
            PetClip.SNOWMAN -> {
                val s = snowman.side
                when {
                    t < 0.8f -> { ptYaw = faceYaw(s, 0.45f); ptPitch = nodPitch(0.12f); clipEase = 4f }
                    t < 4.6f -> {
                        ptYaw = faceYaw(s, 0.48f); ptPitch = nodPitch(0.16f); ptRoll = leanRoll(s, 0.06f); clipEase = 4f
                        snowman.build = min(1f, snowman.build + dt / 3.6f)
                        val k = (t - 0.8f) / 0.55f
                        val pat = sin((k % 1f) * PI.toFloat())
                        ovPitchT += nodPitch(0.16f) * pat
                        ovRollT += leanRoll(s, 0.07f) * pat
                        if (floor(k) != floor((t - dt - 0.8f) / 0.55f)) { vSquash += 0.7f; snow?.consumeSnowNear(snowman.x, 0.5f, rim) }
                    }
                    t < 8.4f -> {
                        snowman.build = 1f
                        ptYaw = faceYaw(s, 0.12f); ptRoll = leanRoll(s, 0.14f); ptPitch = nodPitch(-0.04f)
                        ptPuff = 0.05f + 0.02f * sin(t * 1.8f); clipEase = 2.6f
                        if (t > 4.9f && t - dt <= 4.9f && grounded) { vyDp = -80f; vSquash -= 0.8f }
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.FROZEN -> {
                freezeT += dt
                val ft = freezeT
                when {
                    ft < 0.75f -> {
                        val k = bell(ft, 0f, 0.75f)
                        ptStretchBias = -0.18f * k; ptPitch = nodPitch(-0.18f) * k; ptPuff = 0.06f + 0.14f * k; clipEase = 4.5f
                    }
                    ft < 2.3f -> {
                        val bt = ft - 0.75f
                        val br = sin(bt * 2.1f)
                        ptStretchBias = 0.16f + 0.02f * br; ptPuff = 0.24f + 0.03f * br
                        ptPitch = nodPitch(0.12f); ptRoll = 0.06f; ptYaw = faceYaw(-1, 0.10f)
                        clipEase = 3.2f; clipPuffEase = 3.2f
                    }
                    ft < 5.3f -> {
                        val sc = smoothStep01((ft - 2.3f) / 2.9f)
                        ptSnowCoat = sc; ptPuff = 0.24f + 0.12f * sc
                        ptStretchBias = 0.12f * (1f - sc * 0.5f); ptPitch = nodPitch(0.08f * (1f - sc * 0.5f))
                        ptRoll = 0.04f; ptYaw = 0.06f; clipEase = 2.4f; clipPuffEase = 2.4f
                    }
                    else -> {
                        val ig = smoothStep01((ft - 5.3f) / 2.8f)
                        ptSnowCoat = 1.0f; ptIceBlock = ig; ptFrost = 0.35f * ig; ptPuff = 0.34f
                        ptStretchBias = 0.04f; ptLiftDp = 0.4f * ig; ptYaw = 0.06f; ptPitch = nodPitch(0.04f); ptRoll = -0.02f
                        clipEase = 1.8f; clipPuffEase = 1.8f
                    }
                }
            }
            PetClip.THINKING -> {
                // 3 种不同思考形态轮换（若长思考超过 ~7 秒自动平滑切换下一种，不再单调！）
                if (t >= thinkSwitchAt) {
                    thinkVariant = (thinkVariant + 1) % 3
                    thinkSwitchAt = t + randRange(5.8f, 8.0f)
                    thinkBulbDingAt = t + 2.4f
                }
                when (thinkVariant) {
                    0 -> {
                        // 形态 1：脑门 12 瓣菊花 Loading 转圈圈 + 慢慢鼓胖
                        ptPuff = 0.74f
                        ptYaw = 0.30f * sin(stateTime * 0.9f)
                        ptPitch = 0.12f * cos(stateTime * 0.7f)
                        ptRoll = -0.06f + 0.05f * sin(stateTime * 0.6f)
                        clipEase = 2.4f; clipPuffEase = 2.2f
                    }
                    1 -> {
                        // 形态 2：歪头冥想 + 头顶灵感小灯泡一闪一闪“叮！”爆金星！
                        val sideSgn = if (((t / 2.2f).toInt() % 2) == 0) 1 else -1
                        ptPuff = 0.24f + 0.05f * sin(stateTime * 2.4f)
                        ptRoll = leanRoll(sideSgn, 0.24f)
                        ptYaw = faceYaw(sideSgn, 0.16f)
                        ptPitch = nodPitch(-0.14f)
                        ptLiftDp = 1.6f + 0.8f * sin(stateTime * 2.6f)
                        clipEase = 3.2f; clipPuffEase = 3.2f
                        if (t >= thinkBulbDingAt) {
                            thinkBulbDingAt = t + 3.1f
                            vSquash -= 0.9f
                            repeat(4) { k ->
                                musicNotes.add(
                                    MusicNoteItem(
                                        x = x + randRange(-8f, 8f) * d,
                                        y = y - STAR_RADIUS_DP * 1.38f * d,
                                        vxDp = randRange(-20f, 20f),
                                        vyDp = -randRange(14f, 28f),
                                        kind = 2,
                                        color = if (k % 2 == 0) Color(0xFFFFE57F) else Color(0xFFFFF8C4),
                                        sizeDp = randRange(3.2f, 5.2f),
                                        maxT = 0.95f
                                    )
                                )
                            }
                        }
                    }
                    else -> {
                        // 形态 3：离地微悬浮慢自转 + 3 颗温柔流光小星粒绕轨道运转！
                        ptLiftDp = 8.2f + 2.2f * sin(stateTime * 2.2f)
                        ptPuff = 0.36f + 0.06f * sin(stateTime * 1.8f)
                        ptYaw = sin(stateTime * 1.35f) * 0.72f
                        ptPitch = nodPitch(-0.10f) + 0.08f * cos(stateTime * 1.6f)
                        ptRoll = 0.09f * sin(stateTime * 1.9f)
                        clipEase = 3.0f; clipPuffEase = 2.8f
                    }
                }
            }
            PetClip.STACK_TOWER -> {
                val s = towerSide
                ptYaw = faceYaw(s, 0.42f); ptRoll = leanRoll(s, 0.07f); ptPitch = nodPitch(0.12f); ptPuff = 0.07f; clipEase = 3.5f
                val radii = floatArrayOf(7.6f, 6.7f, 5.9f, 5.2f, 4.6f, 4.1f)
                if (collapseAt < 0f && t >= towerNextAt && tower.size < towerLimit) {
                    tower.add(TowerBall(0.6f, radii[tower.size.coerceAtMost(radii.lastIndex)], randRange(-1.3f, 1.3f), randRange(0f, 6.28f)))
                    towerNextAt = t + randRange(2.0f, 2.6f)
                    snow?.consumeSnowNear(towerX, 1.2f, rim)
                }
                val newest = tower.lastOrNull()
                if (newest != null && newest.rDp < newest.targetRDp - 0.05f) {
                    newest.rDp = min(newest.targetRDp, newest.rDp + dt * newest.targetRDp / 1.1f)
                    val k = t / 0.42f
                    val pat = sin((k % 1f) * PI.toFloat())
                    ovPitchT += nodPitch(0.14f) * pat; ovRollT += leanRoll(s, 0.06f) * pat
                    if (floor(k) != floor((t - dt) / 0.42f)) vSquash += 0.5f
                }
                val n = tower.size
                towerWobble = (if (n >= 3) 0.022f * (n - 2) else 0f) * sin(stateTime * 2.6f)
                if (collapseAt < 0f && newest != null && n >= towerLimit && newest.rDp >= newest.targetRDp - 0.05f) collapseAt = t + 1.0f
                if (collapseAt > 0f) {
                    val k = clamp01(1f - (collapseAt - t) / 1.0f)
                    towerWobble = (0.05f + 0.14f * k) * sin(stateTime * 5.4f)
                    ptRoll = leanRoll(s, 0.17f); ptPuff = 0.12f
                    if (t >= collapseAt) {
                        collapseTower(rim, snow)
                        tumbleDir = -s
                        goClip(PetClip.TOWER_TUMBLE, rim, snow)
                    }
                }
            }
            PetClip.TOWER_TUMBLE -> {
                when {
                    t < 1.9f -> {
                        ptPitch = nodPitch(-1.22f); ptRoll = leanRoll(tumbleDir, 0.35f)
                        ptYaw = 0.12f * sin(t * 3.2f); ptPuff = 0.10f; ptLiftDp = -5.5f
                        clipEase = if (t < 0.45f) 8f else 3f
                    }
                    t < 2.8f -> {
                        clipEase = 5f
                        if (t - dt < 1.9f) { vyDp = -70f; vSquash -= 0.6f }
                    }
                    else -> goClip(if (workActive) pickWorkClip(snow) else PetClip.IDLE, rim, snow)
                }
                if (t > 0.4f && t - dt <= 0.4f) vSquash += 1.5f
            }
            PetClip.DONE_NOD -> {
                ptPuff = 0.05f; clipEase = 4f
                ovPitchT += nodPitch(0.22f) * bell(t, 0.35f, 0.70f) + nodPitch(0.16f) * bell(t, 0.75f, 1.05f)
                if (t > 1.4f) goClip(PetClip.IDLE, rim, snow)
            }
            PetClip.ANNOYED_THROW -> {
                when {
                    t < 0.5f -> {
                        ptPuff = 0.34f; ptRoll = leanRoll(-throwDir, 0.2f); ptYaw = faceYaw(throwDir, 0.3f); ptPitch = nodPitch(-0.12f)
                        clipEase = 7f; clipPuffEase = 8f
                        rawYaw += 0.05f * sin(stateTime * 58f) * smoothStep01(t / 0.2f)
                        ovLiftT -= 1.5f * smoothStep01(t / 0.5f)
                    }
                    t < 1.15f -> {
                        if (!thrown) {
                            thrown = true
                            flyingBalls.add(FlyingBugBall(x + throwDir * 8f * d, y - 10f * d, throwTargetX, throwTargetY))
                            vSquash -= 2.2f
                        }
                        ptPuff = 0.20f; ptRoll = leanRoll(throwDir, 0.2f); ptYaw = faceYaw(throwDir, 0.3f); ptPitch = nodPitch(0.18f)
                        clipEase = 9f; clipPuffEase = 5f
                    }
                    t < 2.4f -> {
                        ptPuff = 0.10f; ptYaw = faceYaw(-throwDir, 0.5f); ptRoll = 0f; ptPitch = nodPitch(-0.10f); clipEase = 3f
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.GLASS_NUZZLE -> {
                when {
                    t < 0.62f -> {
                        val k = smoothStep01(t / 0.62f)
                        ptPuff = 0.04f + 0.26f * k; ptGlassPress = k; ptPitch = nodPitch(0.28f) * k
                        ptZoom = 1f + 0.055f * k; ptLiftDp = 1.4f * k; ptRoll = 0f; clipEase = 6.5f; clipPuffEase = 6f
                    }
                    t < 2.25f -> {
                        val rt = t - 0.62f
                        ptPuff = 0.30f + 0.03f * sin(rt * 4.2f); ptGlassPress = 0.90f + 0.10f * sin(rt * 5.6f)
                        ptPitch = nodPitch(0.28f); ptZoom = 1.055f; ptLiftDp = 1.4f; ptRoll = 0f; clipEase = 7f; clipPuffEase = 5.5f
                        val env = bell(rt, 0f, 1.63f)
                        ovRollT += 0.085f * sin(rt * PI.toFloat() * 2f * 1.25f) * env
                        ovYawT += 0.11f * sin(rt * PI.toFloat() * 2f * 1.25f + 0.7f) * env
                        if (!smudged && rt > 0.25f) {
                            smudged = true
                            glassSmudges.add(GlassSmudge(x, y - 5f * d))
                        }
                    }
                    t < 2.95f -> { clipEase = 4.5f; clipPuffEase = 4f }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.SNOW_PUSH_MISCHIEF -> {
                val md = mischiefDir
                mischiefT += dt
                when (mischiefPhase) {
                    0 -> {
                        ptPuff = 0.10f; ptLiftDp = -1.5f; ptPitch = nodPitch(0.08f); clipEase = 7f
                        when {
                            mischiefT < 0.48f -> { ptYaw = faceYaw(-1, 0.44f); ptRoll = leanRoll(-1, 0.08f) }
                            mischiefT < 0.96f -> { ptYaw = faceYaw(1, 0.44f); ptRoll = leanRoll(1, 0.08f) }
                            mischiefT < 1.28f -> { ptYaw = faceYaw(md, 0.28f); ptRoll = leanRoll(-md, 0.12f) }
                            else -> { mischiefPhase = 1; mischiefT = 0f }
                        }
                    }
                    1 -> {
                        ptYaw = faceYaw(md, 0.34f); ptRoll = leanRoll(md, 0.22f); ptPitch = nodPitch(0.18f); ptPuff = 0.16f; clipEase = 6f
                        waddleStep(md, 50f, dt, 2.5f)
                        mischiefPile = min(1f, mischiefPile + dt * 1.35f)
                        snow?.consumeSnowNear(x + md * 10f * d, 0.45f, rim)
                        if (Random.nextFloat() < 0.28f) spawnSnowSpray(x + md * 14f * d, rim.inputTop - 4f * d, d, 1)
                        val reached = (md > 0 && x >= moveTo) || (md < 0 && x <= moveTo) || mischiefT > 2.8f
                        if (reached && !mischiefShoved) {
                            mischiefShoved = true; mischiefPile = 0f; vSquash -= 1.5f
                            val edgeX = if (md > 0) rim.inputRight + 4f * d else rim.inputLeft - 4f * d
                            spawnSnowSpray(edgeX, rim.inputTop - 8f * d, d, 9)
                            repeat(5) { k ->
                                rimSnowballs.add(
                                    RimSnowball(
                                        x = edgeX + md * (k * 2.5f) * d,
                                        y = rim.inputTop - (5f + k * 3f) * d,
                                        vxDp = md * randRange(24f, 58f),
                                        vyDp = -randRange(14f, 52f),
                                        rDp = randRange(3.6f, 6.6f),
                                        rot = randRange(0f, 6.28f),
                                        mode = SnowballMode.FALLING
                                    )
                                )
                            }
                            mischiefPhase = 2; mischiefT = 0f
                        }
                    }
                    else -> {
                        when {
                            mischiefT < 1.15f -> {
                                ptYaw = faceYaw(md, 0.45f); ptPitch = nodPitch(0.30f); ptRoll = leanRoll(md, 0.16f); clipEase = 4.5f
                                if (mischiefT > 0.65f && mischiefT - dt <= 0.65f) vSquash += 1.4f
                            }
                            mischiefT < 2.15f -> {
                                ptYaw = faceYaw(-md, 0.12f); ptPitch = nodPitch(-0.08f); ptRoll = 0.04f * sin(mischiefT * 5f); ptPuff = 0.04f; clipEase = 4.5f
                            }
                            else -> goClip(PetClip.IDLE, rim, snow)
                        }
                    }
                }
            }
            PetClip.SNOW_HIDE_PEEK -> {
                hideT += dt
                when (hidePhase) {
                    0 -> {
                        val k = smoothStep01(hideT / 1.35f)
                        ptLiftDp = -12.0f * k; ptPuff = 0.06f + 0.24f * k; ptPitch = nodPitch(0.06f)
                        val env = bell(hideT, 0f, 1.35f)
                        ovRollT += 0.14f * sin(hideT * 14f) * env; ovYawT += 0.22f * sin(hideT * 14f + 0.7f) * env
                        clipEase = 5.5f; clipPuffEase = 4f
                        headSnow = approach(headSnow, 0.92f, 2.6f, dt)
                        if (Random.nextFloat() < 0.35f * env) spawnSnowSpray(x + randRange(-10f, 10f) * d, rim.inputTop - 4f * d, d, 1)
                        if (hideT >= 1.35f) { hidePhase = 1; hideT = 0f }
                    }
                    1 -> {
                        ptLiftDp = -12.2f + 0.5f * sin(hideT * 2.2f); ptPuff = 0.28f; ptRoll = 0.02f * sin(hideT * 1.4f); clipEase = 3.5f
                        headSnow = max(headSnow, 0.90f)
                        if (hideT >= 3.2f) { hidePhase = 2; hideT = 0f }
                    }
                    else -> {
                        when {
                            hideT < 0.62f -> {
                                ptLiftDp = -5.2f; ptPuff = 0.16f; ptYaw = 0.32f * sin((hideT / 0.62f) * PI.toFloat() * 2f); clipEase = 6.5f
                            }
                            hideT < 1.55f -> {
                                if (hideT - dt < 0.62f) {
                                    if (grounded) { vyDp = -128f; vSquash -= 1.4f }
                                    shakeT = 0f
                                    spawnSnowSpray(x, y - 6f * d, d, 10)
                                }
                                ptLiftDp = 0f; ptPuff = 0.04f; clipEase = 6f
                            }
                            else -> goClip(PetClip.IDLE, rim, snow)
                        }
                    }
                }
            }
            PetClip.SNOWBALL_JUGGLE -> {
                juggleT += dt
                val jb = juggleBall
                if (jugglePhase == 0 && jb != null && jb.active) {
                    jb.vyDp += GRAVITY_DP * 0.58f * dt
                    jb.x += jb.vxDp * dt * d
                    jb.y += jb.vyDp * dt * d
                    jb.rot += (jb.vxDp * 0.04f + 2.4f) * dt
                    val errDp = (jb.x - x) / d
                    wantVxDp = (errDp * 3.5f).coerceIn(-28f, 28f)
                    ptPitch = nodPitch(-0.22f)
                    val sgn = if (errDp >= 0f) 1 else -1
                    ptYaw = faceYaw(sgn, min(0.28f, abs(errDp) * 0.03f))
                    ptRoll = leanRoll(sgn, min(0.10f, abs(errDp) * 0.01f))
                    ptPuff = 0.08f + 0.05f * clamp01(1f - ((y - jb.y) / d) / 60f)
                    clipEase = 6f
                    val catchY = y - (STAR_RADIUS_DP * 0.82f + jb.rDp * 0.7f) * d
                    if (jb.vyDp > 0f && jb.y >= catchY) {
                        if (jb.hits < jb.targetHits) {
                            jb.hits++; jb.y = catchY; jb.vyDp = -randRange(148f, 178f); jb.vxDp = randRange(-16f, 16f)
                            vSquash -= 1.7f; ovLiftT += 2.6f
                            spawnSnowSpray(jb.x, jb.y + jb.rDp * 0.4f * d, d, 3)
                        } else {
                            jb.active = false; juggleBall = null
                            headSnow = 1.0f; headSnowHold = -99f; vSquash += 2.4f
                            spawnSnowSpray(x, y - STAR_RADIUS_DP * 0.75f * d, d, 11)
                            jugglePhase = 1; juggleT = 0f
                        }
                    }
                } else {
                    when {
                        juggleT < 0.95f -> { ptRoll = 0.16f; ptPitch = nodPitch(0.10f); ptPuff = 0.18f; ptLiftDp = -1.8f; clipEase = 5f }
                        juggleT < 2.15f -> {
                            if (!juggleBonkShake) { juggleBonkShake = true; shakeT = 0f; headSnowHold = 0f }
                            clipEase = 4.5f
                        }
                        else -> goClip(PetClip.IDLE, rim, snow)
                    }
                }
            }
            PetClip.SNOWBALL_KICK -> {
                val kd = kickDir
                val kb = kickBall
                kickT += dt
                if (kb == null || !rimSnowballs.contains(kb)) { goClip(PetClip.IDLE, rim, snow); return }
                when (kickPhase) {
                    0 -> {
                        ptYaw = faceYaw(kd, 0.34f); ptPitch = nodPitch(0.10f); clipEase = 5f
                        val backDir = if (kickBackX >= x) 1 else -1
                        if (abs(kickBackX - x) > 5f * d && kickT < 1.8f) waddleStep(backDir, 34f, dt, 2.2f)
                        else { kickPhase = 1; kickT = 0f }
                    }
                    1 -> {
                        ptYaw = faceYaw(kd, 0.38f); ptPitch = nodPitch(0.16f); ptRoll = leanRoll(-kd, 0.14f)
                        ptPuff = 0.16f; ptLiftDp = -1.8f; ovRollT += 0.08f * sin(kickT * 18f); clipEase = 7f
                        if (kickT >= 0.65f) { kickPhase = 2; kickT = 0f }
                    }
                    2 -> {
                        ptYaw = faceYaw(kd, 0.36f); ptRoll = leanRoll(kd, 0.20f); ptPitch = nodPitch(0.14f); ptPuff = 0.12f; clipEase = 7f
                        val rushDir = if (kb.x >= x) 1 else -1
                        waddleStep(rushDir, 68f, dt, 3.0f)
                        if (abs(kb.x - x) <= (STAR_RADIUS_DP * 0.75f + kb.rDp) * d || kickT > 1.8f) {
                            kb.below = null; kb.mode = SnowballMode.TUMBLING
                            kb.vxDp = kd * randRange(135f, 175f); kb.vyDp = -randRange(75f, 110f)
                            vSquash -= 2.0f; if (grounded) vyDp = -65f
                            spawnSnowSpray(kb.x, kb.y, d, 7)
                            kickPhase = 3; kickT = 0f
                        }
                    }
                    else -> {
                        ptYaw = faceYaw(kd, 0.35f); ptRoll = leanRoll(-kd, 0.15f); ptPitch = nodPitch(-0.14f); ptPuff = 0.20f; clipEase = 5f
                        if (kickT >= 1.55f) goClip(PetClip.IDLE, rim, snow)
                    }
                }
            }
            PetClip.BELLY_SLIDE -> {
                val sd = slideDir
                slideT += dt
                when (slidePhase) {
                    0 -> {
                        ptYaw = faceYaw(sd, 0.28f); ptRoll = leanRoll(-sd, 0.10f); ptPuff = 0.12f; clipEase = 6f
                        waddleStep(-sd, 26f, dt, 2.0f)
                        if (slideT >= 0.55f) {
                            if (grounded) { vyDp = -78f; vSquash -= 1.2f }
                            if (headSnow > 0.05f) { spawnSnowSpray(x, y - 12f * d, d, 3); headSnow = 0f }
                            slidePhase = 1; slideT = 0f
                        }
                    }
                    1 -> {
                        ptYaw = faceYaw(sd, 0.24f); ptPitch = nodPitch(0.86f); ptRoll = leanRoll(sd, 0.28f)
                        ptPuff = 0.24f; ptLiftDp = -1.6f; clipEase = 8f
                        headSnow = 0f; bellySnow = min(0.96f, bellySnow + dt * 1.35f)
                        wantVxDp = sd * max(24f, 118f * (1f - slideT * 0.42f))
                        snow?.consumeSnowNear(x, 0.26f, rim)
                        if (Random.nextFloat() < 0.48f) spawnSnowSpray(x - sd * 10f * d, rim.inputTop - 3f * d, d, 1)
                        val nearCliff = (sd > 0 && x >= slideEdgeX) || (sd < 0 && x <= slideEdgeX)
                        if (nearCliff || slideT > 1.75f) {
                            wantVxDp = 0f; vxDp *= 0.2f; vSquash += 1.4f
                            spawnSnowSpray(x + sd * 10f * d, rim.inputTop - 5f * d, d, 6)
                            slidePhase = 2; slideT = 0f
                        }
                    }
                    else -> {
                        when {
                            slideT < 0.72f -> {
                                ptYaw = faceYaw(sd, 0.42f); ptPitch = nodPitch(0.32f)
                                ptRoll = leanRoll(sd, 0.24f + 0.07f * sin(slideT * 16f)); ptLiftDp = -0.8f; ptPuff = 0.14f; clipEase = 7f
                            }
                            slideT < 1.55f -> {
                                if (slideT - dt < 0.72f) { x -= sd * 6f * d; if (grounded) { vyDp = -72f; vSquash -= 0.9f } }
                                ptYaw = 0.05f; ptPitch = nodPitch(0.16f); ptRoll = 0f; ptPuff = 0.08f; clipEase = 5.5f
                            }
                            slideT < 2.55f -> {
                                if (!slideShook) { slideShook = true; shakeT = 0f }
                                clipEase = 5f
                            }
                            else -> goClip(PetClip.IDLE, rim, snow)
                        }
                    }
                }
            }
            PetClip.MOCHI_YAWN_NAP -> {
                napT += dt
                when {
                    napT < 1.35f -> {
                        val k = bell(napT, 0f, 1.35f)
                        ptStretchBias = -0.26f * k; ptPitch = nodPitch(-0.28f) * k; ptPuff = 0.05f + 0.18f * k; ptLiftDp = 2.0f * k
                        if (napT in 0.45f..0.95f) rawRoll += 0.045f * sin(napT * 46f)
                        clipEase = 5f; clipPuffEase = 4f
                        if (!yawnPuffed && napT > 0.58f) {
                            yawnPuffed = true
                            breathPuffs.add(BreathPuff(x + 5f * d, y - 16f * d, 6f, -14f, 2.6f, 0f))
                            breathPuffs.add(BreathPuff(x + 9f * d, y - 19f * d, 9f, -17f, 3.5f, -0.12f))
                        }
                    }
                    napT < 5.4f -> {
                        val bt = napT - 1.35f
                        val br = sin(bt * 2.2f)
                        ptStretchBias = 0.23f + 0.03f * br; ptPuff = 0.52f + 0.05f * br; ptLiftDp = -1.2f
                        ptPitch = nodPitch(0.14f); ptRoll = 0.10f; ptYaw = faceYaw(-1, 0.14f)
                        clipEase = 3.5f; clipPuffEase = 3.5f
                    }
                    napT < 6.1f -> {
                        if (!sleepBubblePop) { sleepBubblePop = true; vSquash -= 1.3f; spawnSnowSpray(x - 11f * d, y - 5f * d, d, 4) }
                        clipEase = 5f; clipPuffEase = 4.5f
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.CURIOUS_PONDER -> {
                ptYaw = faceYaw(-1, 0.16f); ptRoll = leanRoll(moodDir, 0.30f); ptPitch = nodPitch(-0.08f); ptPuff = 0.18f; ptLiftDp = 1.2f
                clipEase = 5.5f; clipPuffEase = 4.5f
                if (t in 1.1f..1.9f) ptRoll = leanRoll(-moodDir, 0.26f)
                if (t > 2.6f) goClip(PetClip.CURIOUS_TYPING, rim, snow)
            }
            PetClip.SHEEPISH_FLINCH -> {
                when {
                    t < 0.35f -> { ptStretchBias = 0.18f; ptLiftDp = -2.2f; ptPuff = 0.16f; rawYaw += 0.10f * sin(t * 52f); clipEase = 9f }
                    t < 2.1f -> { ptStretchBias = 0.12f; ptLiftDp = -1.6f; ptPitch = nodPitch(0.16f); ptYaw = 0.28f * sin((t - 0.35f) * 3.6f); ptPuff = 0.14f; clipEase = 4.5f }
                    else -> goClip(PetClip.CURIOUS_TYPING, rim, snow)
                }
            }
            PetClip.HAPPY_WIGGLE -> {
                ptPuff = 0.20f; ptPitch = nodPitch(-0.10f)
                val env = bell(t, 0f, 2.0f)
                ovRollT += 0.18f * sin(t * 14f) * env; ovYawT += 0.20f * cos(t * 14f) * env; clipEase = 6f
                if (t > 0.48f && t - dt <= 0.48f && grounded) { vyDp = -96f; vSquash -= 1.0f }
                if (t > 2.1f) goClip(PetClip.CURIOUS_TYPING, rim, snow)
            }
            PetClip.MYSTIC_DIVINE -> {
                val env = bell(t, 0f, 3.2f)
                ptLiftDp = 11.5f * smoothStep01(min(t / 0.7f, (3.2f - t) / 0.7f))
                ptPuff = 0.42f * env; ptYaw = sin(t * 2.2f) * 0.65f; ptPitch = nodPitch(-0.12f) * env; ptRoll = 0.10f * sin(t * 3.1f)
                clipEase = 4.5f; clipPuffEase = 3.5f
                if (t > 3.2f) goClip(PetClip.CURIOUS_TYPING, rim, snow)
            }
            PetClip.PC_FIRE_WORK -> {
                val s = pcSide
                pcT += dt
                val t2 = pcT
                when {
                    t2 < 2.4f -> {
                        ptYaw = faceYaw(s, 0.44f); ptPitch = nodPitch(0.16f); ptRoll = leanRoll(s, 0.08f)
                        ovPitchT += nodPitch(0.09f) * max(0f, sin(t2 * 11f)); clipEase = 5f
                    }
                    t2 < 3.5f -> {
                        if (t2 - dt < 2.4f && grounded) { vyDp = -82f; vSquash -= 1.0f }
                        ptYaw = faceYaw(s, 0.46f); ptPitch = nodPitch(0.18f); ptRoll = leanRoll(s, 0.14f); ptPuff = 0.14f
                        ovPitchT += nodPitch(0.12f) * sin(t2 * 24f); clipEase = 7f
                    }
                    t2 < 5.5f -> {
                        pcFire = approach(pcFire, 1f, 4.5f, dt)
                        if (t2 - dt < 3.5f) { vxDp = -s * 55f; vyDp = -52f; vSquash += 1.4f }
                        ptYaw = faceYaw(s, 0.36f); ptRoll = leanRoll(-s, 0.22f); ptPitch = nodPitch(-0.10f); ptPuff = 0.28f
                        rawYaw += 0.06f * sin(stateTime * 54f); clipEase = 7f
                    }
                    t2 < 7.8f -> {
                        ptYaw = faceYaw(s, 0.42f); ptPitch = nodPitch(0.10f); ptPuff = 0.16f; clipEase = 8f
                        val throwTimes = floatArrayOf(5.75f, 6.38f, 7.02f)
                        for (k in throwTimes.indices) {
                            if (pcThrowsDone == k && t2 >= throwTimes[k]) {
                                pcThrowsDone = k + 1; vSquash -= 1.5f; ptRoll = leanRoll(s, 0.24f)
                                pcSnowballs.add(PcSnowball(x + s * 10f * d, y - 6f * d, pcX, rim.inputTop - 16f * d))
                            }
                        }
                        ovRollT += leanRoll(s, 0.16f) * sin((t2 - 5.5f) * 10f)
                    }
                    t2 < 9.7f -> {
                        pcFire = approach(pcFire, 0f, 8f, dt); pcSmoke = approach(pcSmoke, 1f, 3.5f, dt)
                        ptYaw = faceYaw(s, 0.44f); ptPitch = nodPitch(0.14f); ptRoll = leanRoll(-s, 0.10f); ptPuff = 0.08f; clipEase = 4f
                        if (Random.nextFloat() < 0.22f) {
                            pcSmokes.add(PcSmoke(pcX + randRange(-4f, 4f) * d, rim.inputTop - 25f * d, randRange(-4f, 4f), -randRange(12f, 20f), 3.0f))
                        }
                    }
                    t2 < 11.7f -> {
                        pcSmoke = approach(pcSmoke, 0f, 4f, dt); pcSuccess = approach(pcSuccess, 1f, 5f, dt)
                        if (t2 - dt < 9.7f) {
                            if (grounded) { vyDp = -105f; vSquash -= 1.3f }
                            repeat(5) { k ->
                                musicNotes.add(MusicNoteItem(x + randRange(-12f, 12f) * d, y - 16f * d, randRange(-18f, 18f), -randRange(20f, 38f), 2, if (k % 2 == 0) Color(0xFFFFD452) else Color(0xFF4ADE80), randRange(4.2f, 6.2f), 0f, 1.2f))
                            }
                        }
                        ptYaw = 0f; ptPitch = nodPitch(-0.08f); ptPuff = 0.14f
                        ovRollT += 0.14f * sin((t2 - 9.7f) * 12f) * bell(t2 - 9.7f, 0f, 1.8f); clipEase = 5.5f
                    }
                    else -> goClip(if (workActive) pickWorkClip(snow) else PetClip.IDLE, rim, snow)
                }
            }
            PetClip.FROZEN_SWEAT_DROP -> {
                sweatT += dt
                val st = sweatT
                when {
                    st < 2.2f -> {
                        ptStretchBias = 0.15f; ptPuff = 0.34f; ptLiftDp = -1.2f; ptPitch = nodPitch(0.14f)
                        ptRoll = 0.10f * sin(st * 2.8f); ptYaw = faceYaw(-1, 0.10f); clipEase = 4.5f; clipPuffEase = 4f
                    }
                    st < 3.1f -> {
                        if (st - dt < 2.2f) vSquash -= 1.0f
                        ptPitch = nodPitch(0.22f); ptRoll = -0.10f; ptPuff = 0.12f; clipEase = 5f
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
                sweatDrop?.let { sd ->
                    if (!sd.dropped) {
                        sd.x = x + 11.5f * d
                        sd.y = y - 11f * d + min(5.5f, st * 7.5f) * d
                        if (st > 0.65f) {
                            val wasFrozen = sd.frozen >= 0.85f
                            sd.frozen = min(1f, (st - 0.65f) / 0.45f)
                            if (!wasFrozen && sd.frozen >= 0.85f) {
                                musicNotes.add(MusicNoteItem(sd.x, sd.y, 6f, -14f, 2, Color(0xFF8AE2FF), 5.5f, 0f, 0.7f))
                            }
                        }
                        if (st > 1.35f) { sd.dropped = true; sd.vxDp = 14f; sd.vyDp = -12f }
                    } else {
                        sd.vyDp += GRAVITY_DP * 0.78f * dt
                        sd.x += sd.vxDp * dt * d; sd.y += sd.vyDp * dt * d
                        val gy = rim.inputTop - 3f * d
                        if (sd.y >= gy) {
                            sd.y = gy
                            if (!sd.bounced) { sd.vyDp *= -0.34f; sd.vxDp *= 0.55f; sd.bounced = true }
                            else { sd.vyDp = 0f; sd.vxDp *= 0.85f }
                        }
                        if (st > 2.5f) sd.alpha = max(0f, 1f - (st - 2.5f) / 0.6f)
                    }
                }
            }
            PetClip.COOL_SHADES -> {
                shadesT += dt
                if (shadesT < 4.2f) {
                    ptPitch = nodPitch(-0.15f); ptYaw = 0.22f * sin(shadesT * 1.4f); ptRoll = -0.04f + 0.11f * sin(shadesT * 2.8f)
                    ptPuff = 0.18f; clipEase = 5f; clipPuffEase = 4.5f
                    if (shadesT > 0.36f && shadesT - dt <= 0.36f) vSquash += 1.1f
                } else goClip(PetClip.IDLE, rim, snow)
            }
            PetClip.MUSIC_VIBE -> {
                musicT += dt; musicSpawnT -= dt
                val beat = abs(sin(musicT * 5.2f))
                ptPuff = 0.14f + 0.06f * beat; ptPitch = nodPitch(-0.08f)
                ovRollT += 0.20f * sin(musicT * 5.2f); ovYawT += 0.18f * cos(musicT * 5.2f); ovLiftT += 3.2f * beat; clipEase = 6.5f
                if (musicSpawnT <= 0f && musicT < 3.6f) {
                    musicSpawnT = 0.42f
                    val side = if (Random.nextFloat() < 0.5f) -1 else 1
                    val cols = arrayOf(Color(0xFF8B7CF6), Color(0xFF60A5FA), Color(0xFFF472B6), Color(0xFF38BDF8))
                    musicNotes.add(
                        MusicNoteItem(
                            x = x + side * randRange(12f, 20f) * d,
                            y = y - randRange(8f, 18f) * d,
                            vxDp = side * randRange(6f, 14f),
                            vyDp = -randRange(18f, 28f),
                            kind = if (Random.nextFloat() < 0.72f) (if (Random.nextFloat() < 0.5f) 0 else 1) else 2,
                            color = cols[Random.nextInt(cols.size)],
                            sizeDp = randRange(6.5f, 9.2f),
                            maxT = 1.55f
                        )
                    )
                }
                if (musicT > 4.3f) goClip(PetClip.IDLE, rim, snow)
            }
            PetClip.CNY_SNOW_TEXT -> {
                // v4.5 提速版春节「新年快乐」3D 小雪团动画（节奏轻快约 1.55×，从左到右麻溜堆字 → 开心蹦跶撒星 → 洒脱散落！）
                cnyT += dt
                val startX = rim.inputLeft + rim.span * 0.18f
                val endX = rim.inputLeft + rim.span * 0.84f
                when {
                    cnyT < 2.40f -> {
                        val wantX = startX + (endX - startX) * clamp01(cnyT / 2.25f)
                        val diffPx = wantX - x
                        if (abs(diffPx) > 3.5f * d) {
                            waddleStep(if (diffPx >= 0f) 1 else -1, min(110f, abs(diffPx / d) * 4.6f), dt, 3.6f)
                        }
                        ptYaw = faceYaw(if (diffPx >= 0f) 1 else -1, 0.30f); ptPitch = nodPitch(0.14f); ptPuff = 0.12f
                        ovPitchT += nodPitch(0.12f) * max(0f, sin(cnyT * 16f)); clipEase = 7.5f
                    }
                    cnyT < 4.95f -> {
                        if (cnyT - dt < 2.40f && grounded) {
                            vyDp = -108f; vSquash -= 1.35f
                            repeat(6) { k ->
                                musicNotes.add(MusicNoteItem(x + randRange(-14f, 14f) * d, y - 16f * d, randRange(-18f, 18f), -randRange(22f, 38f), 2, if (k % 2 == 0) Color(0xFF7DD3FC) else Color(0xFFFDE047), randRange(4.2f, 6.2f), 0f, 1.15f))
                            }
                        }
                        ptYaw = faceYaw(-1, 0.25f); ptPitch = nodPitch(-0.08f); ptPuff = 0.16f
                        ovRollT += 0.14f * sin((cnyT - 2.40f) * 7.8f) * bell(cnyT - 2.40f, 0f, 2.35f); clipEase = 5.5f
                    }
                    cnyT < 6.10f -> clipEase = 4.5f
                    else -> { cnyBalls = emptyList(); goClip(PetClip.IDLE, rim, snow) }
                }
            }
            PetClip.XMAS_TREE_TOPPER -> {
                // v4.5 真·刚体重力倒立摆物理 + 严格零穿模输入框 + 震落弹跳彩球 + TOWER_TUMBLE 仰摔进雪地 + 原地蹦起抖雪（绝不瞬移！）
                val s = treeSide
                treeT += dt
                val tt = treeT

                // 更新震落的小彩球物理（带真实重力与雪面弹跳滚落）
                for (oi in treeOrnaments.lastIndex downTo 0) {
                    val o = treeOrnaments[oi]
                    o.vyDp += GRAVITY_DP * 0.92f * dt
                    o.x += o.vxDp * dt * d
                    o.y += o.vyDp * dt * d
                    o.life -= dt * 0.45f
                    val gy = rim.inputTop - (snow?.getDriftHeightPxAtX(o.x, rim) ?: 0f) * 0.45f - o.rDp * d
                    if (o.x > rim.inputLeft + 2f * d && o.x < rim.inputRight - 2f * d && o.y >= gy) {
                        o.y = gy
                        if (abs(o.vyDp) > 45f) {
                            o.vyDp *= -0.44f
                            o.vxDp *= 0.80f
                        } else {
                            o.vyDp = 0f
                            o.vxDp *= 0.25f.pow(dt)
                        }
                    }
                    if (o.life <= 0f || o.y > rim.canvasHeight + 10f * d) {
                        treeOrnaments.removeAt(oi)
                    }
                }

                when (treePhase) {
                    0 -> {
                        // 第 1 幕：远处长出大圣诞树
                        treeBuild = smoothStep01(tt / 1.12f)
                        ptZoom = 1f
                        ptYaw = faceYaw(s, 0.42f); ptPitch = nodPitch(-0.10f); ptRoll = leanRoll(s, 0.08f)
                        if (tt > 0.85f) {
                            val u = smoothStep01((tt - 0.85f) / 0.34f)
                            ptStretchBias = 0.14f * u; ptBendFwd = 0.22f * u; ptLiftDp = -1.6f * u; ptPuff = 0.12f * u
                        }
                        clipEase = 6.0f
                        if (tt >= 1.20f) { treePhase = 1; treeT = 0f }
                    }
                    1 -> {
                        // 第 2 幕：冲上树尖缩成 0.62× 迷你树顶星
                        treeBuild = 1f
                        val u = smoothStep01(tt / 0.62f)
                        if (!treeJumped) {
                            treeJumped = true
                            vSquash -= 1.4f
                            spawnSnowSpray(treeStartX, rim.inputTop - 4f * d, d, 5)
                        }
                        x = treeStartX + (treeX - treeStartX) * u
                        ptLiftDp = 52.5f * u + sin(u * PI.toFloat()) * 15f
                        ptZoom = 1.0f - 0.38f * u
                        ptYaw = faceYaw(s, 0.22f * (1f - u))
                        ptRoll = leanRoll(s, 0.18f * sin(u * PI.toFloat()))
                        ptPuff = 0.08f
                        clipEase = 15f
                        if (tt >= 0.62f) { treePhase = 2; treeT = 0f }
                    }
                    2 -> {
                        // 第 3 幕：坐稳树尖优雅原地转 2 圈点亮星灯，末尾重心微微偏斜触发刚体倒塌
                        val u = clamp01(tt / 1.30f)
                        if (tt - dt < 0.02f) {
                            vSquash += 1.2f
                            repeat(7) { k ->
                                musicNotes.add(
                                    MusicNoteItem(
                                        x = treeX + randRange(-15f, 15f) * d,
                                        y = rim.inputTop - randRange(46f, 62f) * d,
                                        vxDp = randRange(-16f, 16f),
                                        vyDp = -randRange(18f, 32f),
                                        kind = 2,
                                        color = if (k % 2 == 0) Color(0xFFFFEE9C) else Color(0xFFFFF8D6),
                                        sizeDp = randRange(3.6f, 5.4f),
                                        maxT = 1.20f
                                    )
                                )
                            }
                        }
                        if (Random.nextFloat() < 0.14f) {
                            musicNotes.add(
                                MusicNoteItem(
                                    x = treeX + randRange(-18f, 18f) * d,
                                    y = rim.inputTop - randRange(12f, 52f) * d,
                                    vxDp = randRange(-5f, 5f),
                                    vyDp = -randRange(14f, 24f),
                                    kind = 2,
                                    color = if (Random.nextFloat() < 0.55f) Color(0xFFFFF1A8) else Color(0xFFFFF9DC),
                                    sizeDp = randRange(2.6f, 4.4f),
                                    maxT = 1.0f
                                )
                            )
                        }
                        treeLit = approach(treeLit, 1f, 4.5f, dt)
                        ptZoom = 0.62f
                        val slip = smoothStep01((u - 0.82f) / 0.18f)
                        treeTilt = s * 0.12f * slip * slip
                        x = treeX + sin(treeTilt) * 52f * d
                        ptLiftDp = 52.5f * cos(treeTilt)
                        ptRoll = treeTilt
                        ptYaw = s * (u * PI.toFloat() * 4.0f)
                        ptPitch = nodPitch(-0.04f); ptPuff = 0.08f
                        clipEase = 22f
                        if (tt >= 1.30f) {
                            treePhase = 3; treeT = 0f
                            treeAngVel = s * 0.55f
                            treeBounces = 0
                        }
                    }
                    3 -> {
                        // 第 4 幕：真·刚体重力倒立摆倒塌！angAcc = (g/L)*sin(theta)，沉重带重量感
                        val restAng = 1.32f
                        val angAcc = s * 22.0f * sin(abs(treeTilt) + 0.16f)
                        treeAngVel += angAcc * dt
                        treeTilt += treeAngVel * dt
                        treeLit = max(0f, treeLit - dt * 3.0f)

                        if (abs(treeTilt) >= restAng) {
                            treeTilt = s * restAng
                            if (abs(treeAngVel) > 1.35f && treeBounces < 2) {
                                treeAngVel = -treeAngVel * 0.28f
                                treeBounces++
                                if (!treeFallSplashed) {
                                    treeFallSplashed = true
                                    val hitX = clampRimX(treeX + s * 34f * d, rim, 12f)
                                    spawnSnowSpray(hitX, rim.inputTop - 6f * d, d, 14)
                                    snow?.consumeSnowNear(hitX, 2.2f, rim)
                                    val oCols = arrayOf(Color(0xFFF48BA1), Color(0xFFFFE59E), Color(0xFFE34252))
                                    for (oi in 0 until 3) {
                                        treeOrnaments.add(
                                            TreeOrnament(
                                                x = treeX + s * (18f + oi * 11f) * d,
                                                y = rim.inputTop - randRange(9f, 18f) * d,
                                                vxDp = s * randRange(24f, 68f),
                                                vyDp = -randRange(46f, 98f),
                                                rDp = randRange(2.1f, 2.9f),
                                                color = oCols[oi],
                                                life = 1.0f
                                            )
                                        )
                                    }
                                }
                            } else {
                                treeAngVel = 0f
                            }
                        }

                        if (abs(treeTilt) < 0.72f) {
                            x = clampRimX(treeX + sin(treeTilt) * 52f * d, rim, 16f)
                            ptLiftDp = 52.5f * cos(treeTilt)
                            ptZoom = 0.62f
                            ptRoll = treeTilt * 1.1f
                            ptYaw = 0f
                            clipEase = 20f
                        } else {
                            // 离树瞬间按真实抛物线甩出，切入 TOWER_TUMBLE 同款真重力仰摔！
                            treePhase = 4
                            treeTumbleT = 0f
                            vxDp = s * 58f
                            vyDp = -52f
                            grounded = false
                            liftDp = 0f; ptLiftDp = 0f
                            headSnow = min(1f, max(headSnow + 0.42f, 0.45f))
                        }
                    }
                    else -> {
                        // 第 5 幕：树完成沉重弹稳 + 小星仰摔雪堆 → 原地蹦起抖雪恢复 1.0×（绝不瞬移回原位！）
                        val restAng = 1.32f
                        if (abs(treeTilt) < restAng || abs(treeAngVel) > 0.05f) {
                            val angAcc = s * 22.0f * sin(abs(treeTilt) + 0.16f)
                            treeAngVel += angAcc * dt
                            treeTilt += treeAngVel * dt
                            if (abs(treeTilt) >= restAng) {
                                treeTilt = s * restAng
                                if (abs(treeAngVel) > 1.35f && treeBounces < 2) {
                                    treeAngVel = -treeAngVel * 0.28f
                                    treeBounces++
                                    if (!treeFallSplashed) {
                                        treeFallSplashed = true
                                        val hitX = clampRimX(treeX + s * 34f * d, rim, 12f)
                                        spawnSnowSpray(hitX, rim.inputTop - 6f * d, d, 14)
                                        snow?.consumeSnowNear(hitX, 2.2f, rim)
                                        val oCols = arrayOf(Color(0xFFF48BA1), Color(0xFFFFE59E), Color(0xFFE34252))
                                        for (oi in 0 until 3) {
                                            treeOrnaments.add(
                                                TreeOrnament(
                                                    x = treeX + s * (18f + oi * 11f) * d,
                                                    y = rim.inputTop - randRange(9f, 18f) * d,
                                                    vxDp = s * randRange(24f, 68f),
                                                    vyDp = -randRange(46f, 98f),
                                                    rDp = randRange(2.1f, 2.9f),
                                                    color = oCols[oi],
                                                    life = 1.0f
                                                )
                                            )
                                        }
                                    }
                                } else {
                                    treeAngVel = 0f
                                }
                            }
                        }
                        treeLit = max(0f, treeLit - dt * 3.0f)
                        treeTumbleT += dt
                        val tb = treeTumbleT
                        when {
                            tb < 1.55f -> {
                                // 100% TOWER_TUMBLE 仰摔进雪堆里微微挣扎！
                                ptPitch = nodPitch(-1.22f)
                                ptRoll = leanRoll(s, 0.35f)
                                ptYaw = 0.12f * sin(tb * 3.4f)
                                ptPuff = 0.10f
                                ptLiftDp = -5.5f
                                ptZoom = 0.68f + 0.14f * smoothStep01(tb / 0.55f)
                                clipEase = if (tb < 0.45f) 8f else 3f
                                if (tb > 0.36f && tb - dt <= 0.36f) {
                                    vSquash += 1.6f
                                    spawnSnowSpray(x, rim.inputTop - 5f * d, d, 7)
                                }
                            }
                            tb < 2.65f -> {
                                // 原地骨碌蹦起站直 + 可爱抖雪 + 树平滑淡出 + 自然恢复 1.0×（绝不横向瞬移！）
                                if (tb - dt < 1.55f) {
                                    vxDp *= 0.15f
                                    vyDp = -76f
                                    vSquash -= 0.75f
                                    if (headSnow > 0.08f) shakeT = 0f
                                }
                                val u = smoothStep01((tb - 1.55f) / 1.00f)
                                treeBuild = max(0f, treeBuild - dt * 1.45f)
                                ptZoom = 0.82f + 0.18f * u
                                ptLiftDp = 0f; ptPitch = 0f
                                ptRoll = -0.04f + 0.06f * sin(u * PI.toFloat() * 2f)
                                ptYaw = faceYaw(-s, 0.14f * (1f - u))
                                clipEase = 5.5f
                            }
                            else -> {
                                treeBuild = 0f; treeLit = 0f; treeTilt = 0f; treeAngVel = 0f
                                treeOrnaments.clear(); ptZoom = 1f
                                goClip(PetClip.IDLE, rim, snow)
                            }
                        }
                    }
                }
            }
            PetClip.XMAS_WREATH_PEEK -> {
                // v4.4 新增圣诞第 4 幕：立体蓬松松枝红果花环（配精致缩小版红丝绒蝴蝶结）——洞后探头 → 咕溜穿洞蹭晃 → 钻出踩框开心抖身！
                wreathT += dt
                val wt = wreathT
                val wAcc = -28f * wreathTilt - 4.2f * wreathTiltV
                wreathTiltV += wAcc * dt
                wreathTilt += wreathTiltV * dt
                when {
                    wt < 0.42f -> {
                        wreathBuild = smoothStep01(wt / 0.42f)
                        ptZoom = 0.74f
                        ptLiftDp = 24f
                        ptYaw = 0.22f; ptBendFwd = 0.12f
                        x = approach(x, wreathX - 9f * d, 8f, dt)
                        clipEase = 8f
                    }
                    wt < 1.85f -> {
                        wreathBuild = 1f
                        val u = wt - 0.42f
                        ptZoom = 0.78f
                        ptLiftDp = 24f + sin(u * 3.0f) * 1.8f
                        val peekX = wreathX + sin(u * 2.2f) * 8.5f * d
                        x = approach(x, peekX, 6f, dt)
                        ptYaw = -sin(u * 2.2f) * 0.34f
                        ptRoll = sin(u * 2.2f) * 0.12f
                        ptBendFwd = 0.24f
                        ptPuff = 0.08f
                        clipEase = 7f
                    }
                    wt < 2.85f -> {
                        wreathBuild = 1f
                        val u = smoothStep01((wt - 1.85f) / 1.0f)
                        if (wt - dt < 1.85f) {
                            wreathTiltV += 2.2f
                            vSquash -= 0.9f
                        }
                        x = approach(x, wreathX + 6f * d * u, 7f, dt)
                        ptZoom = 0.78f + 0.22f * u
                        ptLiftDp = 24f * (1f - u) + sin(u * PI.toFloat()) * 5f
                        ptBendFwd = 0.36f * sin(u * PI.toFloat())
                        ptYaw = -0.16f * sin(u * PI.toFloat())
                        ptPuff = 0.12f
                        clipEase = 10f
                    }
                    wt < 4.35f -> {
                        if (!wreathSprinkled) {
                            wreathSprinkled = true
                            vSquash += 1.6f
                            hatPomVel += 4.5f
                            wreathTiltV -= 1.5f
                            repeat(6) { k ->
                                musicNotes.add(
                                    MusicNoteItem(
                                        x = wreathX + randRange(-18f, 18f) * d,
                                        y = rim.inputTop - randRange(22f, 46f) * d,
                                        vxDp = randRange(-18f, 18f),
                                        vyDp = -randRange(14f, 28f),
                                        kind = 2,
                                        color = if (k % 2 == 0) Color(0xFFFDE047) else Color(0xFFFCA5A5),
                                        sizeDp = randRange(3.2f, 5.0f),
                                        maxT = 1.1f
                                    )
                                )
                            }
                        }
                        wreathBuild = if (wt > 3.65f) max(0f, 1f - (wt - 3.65f) / 0.70f) else 1f
                        ptZoom = 1f; ptLiftDp = 0f
                        ptYaw = 0.16f * sin((wt - 2.85f) * 4.5f)
                        ptRoll = -0.04f + 0.08f * sin((wt - 2.85f) * 7.5f)
                        ptPuff = 0.10f
                        clipEase = 6.5f
                    }
                    else -> {
                        wreathBuild = 0f
                        goClip(PetClip.IDLE, rim, snow)
                    }
                }
            }
            PetClip.XMAS_GIFT_BOX -> {
                // 拆圣诞礼盒 · 魔丸翻车盲盒（74% 香槟金星尘糖果惊喜 / 26% 弹出 bug 雪球直接糊脑门！）
                val s = giftSide
                giftT += dt
                val gt = giftT
                when {
                    gt < 1.35f -> {
                        // 第 1 幕：奶油金丝带 3D 礼盒落地，小星鬼鬼祟祟凑近歪头打量
                        ptYaw = faceYaw(s, 0.45f); ptPitch = nodPitch(0.16f); ptRoll = leanRoll(s, 0.12f); clipEase = 5f
                    }
                    gt < 2.45f -> {
                        // 第 2 幕：用角尖轻轻戳两下蝴蝶结，盒盖微微颤动
                        val u = gt - 1.35f
                        ptYaw = faceYaw(s, 0.48f); ptPitch = nodPitch(0.20f); ptPuff = 0.10f; clipEase = 7f
                        val poke = bell(u, 0.10f, 0.48f) + bell(u, 0.56f, 0.96f)
                        ovRollT += leanRoll(s, 0.18f) * poke
                        ovPitchT += nodPitch(0.14f) * poke
                        if ((u > 0.28f && u - dt <= 0.28f) || (u > 0.76f && u - dt <= 0.76f)) {
                            vSquash += 0.8f
                        }
                    }
                    gt < 5.65f -> {
                        // 第 3 幕：盒盖“砰”地弹飞旋转！
                        if (!giftOpened) {
                            giftOpened = true
                            giftLidX = giftX
                            giftLidY = rim.inputTop - 16f * d
                            giftLidVx = s * randRange(26f, 44f)
                            giftLidVy = -randRange(118f, 148f)
                            if (giftIsBug) {
                                // 魔丸彩蛋：直接弹出一颗 bug 磨砂雪球糊小星脑门上！
                                vSquash += 1.4f
                                spawnSnowSpray(giftX, rim.inputTop - 16f * d, d, 6)
                            } else {
                                // 惊喜星尘糖果雨！
                                if (grounded) { vyDp = -92f; vSquash -= 1.5f }
                                val cols = arrayOf(Color(0xFFFFDF82), Color(0xFFFFF4C8), Color(0xFFF9A8D4), Color(0xFF93C5FD))
                                repeat(9) { k ->
                                    musicNotes.add(
                                        MusicNoteItem(
                                            x = giftX + randRange(-6f, 6f) * d,
                                            y = rim.inputTop - 16f * d,
                                            vxDp = randRange(-38f, 38f),
                                            vyDp = -randRange(32f, 68f),
                                            kind = 2,
                                            color = cols[k % cols.size],
                                            sizeDp = randRange(4.0f, 6.8f),
                                            maxT = randRange(1.2f, 1.8f)
                                        )
                                    )
                                }
                            }
                        }
                        // 更新弹飞的 3D 盒盖物理
                        giftLidVy += GRAVITY_DP * 0.72f * dt
                        giftLidX += giftLidVx * dt * d
                        giftLidY += giftLidVy * dt * d
                        giftLidRot += s * 7.5f * dt
                        if (giftLidY > rim.inputTop - 4f * d) {
                            giftLidY = rim.inputTop - 4f * d
                            giftLidVy *= -0.25f
                            giftLidVx *= 0.68f
                        }

                        val u = gt - 2.45f
                        if (giftIsBug) {
                            if (!giftBugHit && u >= 0.42f) {
                                giftBugHit = true
                                faceSnow = 1.0f
                                headSnowHold = -99f
                                vSquash += 2.5f
                                spawnSnowSpray(x, y - 2f * d, d, 10)
                            }
                            when {
                                u < 1.55f -> {
                                    // 脑门被 bug 雪球糊满，原地僵住呆滞一秒
                                    ptRoll = leanRoll(-s, 0.14f); ptPitch = nodPitch(0.12f); ptPuff = 0.22f; ptLiftDp = -1.8f; clipEase = 6f
                                }
                                u < 2.85f -> {
                                    if (u - dt < 1.55f) { shakeT = 0f; headSnowHold = 0f }
                                    clipEase = 4.5f
                                }
                            }
                        } else {
                            // 惊喜路线：先吓一跳后仰，接着开心蹦跶两下！
                            when {
                                u < 0.45f -> {
                                    ptRoll = leanRoll(-s, 0.20f); ptPitch = nodPitch(-0.18f); ptPuff = 0.22f; clipEase = 8f
                                }
                                else -> {
                                    ptYaw = faceYaw(s, 0.14f); ptPitch = nodPitch(-0.08f); ptPuff = 0.16f; clipEase = 5.5f
                                    ovRollT += 0.16f * sin(u * 12f) * bell(u, 0.45f, 2.4f)
                                    if (u > 0.95f && u - dt <= 0.95f && grounded) { vyDp = -88f; vSquash -= 1.0f }
                                }
                            }
                        }
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.XMAS_SLED_DASH -> {
                // 迷你雪橇漂移翻车：退步上复古木雪橇 → 高速滋溜滑冲一路溅粉雪 → 悬崖急刹，一车雪球全顺惯性飞下去！
                val sd = sledDir
                sledT += dt
                when (sledPhase) {
                    0 -> {
                        ptYaw = faceYaw(sd, 0.30f); ptRoll = leanRoll(-sd, 0.12f); ptPuff = 0.12f; clipEase = 6f
                        waddleStep(-sd, 24f, dt, 2.0f)
                        if (sledT >= 0.62f) {
                            vSquash -= 1.0f
                            sledPhase = 1; sledT = 0f
                        }
                    }
                    1 -> {
                        ptYaw = faceYaw(sd, 0.32f); ptPitch = nodPitch(0.24f); ptRoll = leanRoll(sd, 0.18f)
                        ptPuff = 0.14f; ptLiftDp = 3.2f; clipEase = 8f
                        wantVxDp = sd * max(42f, 124f * (1f - sledT * 0.24f))
                        snow?.consumeSnowNear(x, 0.22f, rim)
                        if (Random.nextFloat() < 0.52f) {
                            spawnSnowGrit(x - sd * 12f * d, rim.inputTop - 2.5f * d, sd.toFloat(), d, 1)
                        }
                        val atEdge = (sd > 0 && x >= sledBrakeX) || (sd < 0 && x <= sledBrakeX)
                        if (atEdge || sledT > 1.75f) {
                            wantVxDp = 0f; vxDp *= 0.15f; vSquash += 1.6f
                            if (!sledDumped) {
                                sledDumped = true
                                val dumpX = x + sd * 10f * d
                                if (snow != null) {
                                    spawnSnowSpray(dumpX, rim.inputTop - 6f * d, d, 8)
                                    repeat(4) { k ->
                                        rimSnowballs.add(
                                            RimSnowball(
                                                x = dumpX + sd * (k * 2.4f) * d,
                                                y = rim.inputTop - (7f + k * 3.2f) * d,
                                                vxDp = sd * randRange(58f, 96f),
                                                vyDp = -randRange(28f, 64f),
                                                rDp = randRange(3.6f, 5.4f),
                                                rot = randRange(0f, 6.28f),
                                                mode = SnowballMode.FALLING
                                            )
                                        )
                                    }
                                } else {
                                    repeat(5) { k ->
                                        musicNotes.add(MusicNoteItem(dumpX, rim.inputTop - 12f * d, sd * randRange(18f, 40f), -randRange(20f, 44f), 2, Color(0xFFFFE58A), randRange(3.5f, 5.4f), 0f, 1.0f))
                                    }
                                }
                            }
                            sledPhase = 2; sledT = 0f
                        }
                    }
                    else -> {
                        when {
                            sledT < 1.35f -> {
                                // 惊险刹住后探头往下瞄一眼，装作无事发生
                                ptYaw = faceYaw(sd, 0.44f); ptPitch = nodPitch(0.32f); ptRoll = leanRoll(sd, 0.14f)
                                ptLiftDp = 3.0f * (1f - smoothStep01((sledT - 0.85f) / 0.5f)); clipEase = 5f
                            }
                            sledT < 2.15f -> {
                                ptYaw = faceYaw(-sd, 0.14f); ptPitch = nodPitch(-0.06f); ptRoll = 0.04f; ptLiftDp = 0f; clipEase = 4.5f
                            }
                            else -> goClip(PetClip.IDLE, rim, snow)
                        }
                    }
                }
            }
            PetClip.WORK_NOTES -> {
                // 干活形态（无雪也能演！）：趴低身子飞速赶工写小纸条，身边不停飘起迷你发光代码便签！
                workNotesT += dt
                workNoteSpawnT -= dt
                val tapBeat = abs(sin(workNotesT * 11.5f))
                ptYaw = faceYaw(moodDir, 0.24f) + 0.08f * sin(workNotesT * 5.2f)
                ptPitch = nodPitch(0.22f) + nodPitch(0.10f) * tapBeat
                ptRoll = leanRoll(moodDir, 0.08f) + 0.07f * sin(workNotesT * 11.5f)
                ptPuff = 0.10f + 0.04f * tapBeat
                ptStretchBias = 0.08f * tapBeat
                clipEase = 8f
                if (workNoteSpawnT <= 0f) {
                    workNoteSpawnT = randRange(0.45f, 0.72f)
                    val cols = arrayOf(Color(0xFF93C5FD), Color(0xFFF9A8D4), Color(0xFFFDE68A), Color(0xFF86EFAC))
                    val side = if (Random.nextFloat() < 0.5f) -1 else 1
                    workNotes.add(
                        WorkNoteItem(
                            x = x + side * randRange(10f, 18f) * d,
                            y = y - randRange(6f, 14f) * d,
                            vxDp = side * randRange(8f, 18f),
                            vyDp = -randRange(20f, 32f),
                            rot = randRange(-0.28f, 0.28f),
                            color = cols[Random.nextInt(cols.size)],
                            maxT = 1.45f
                        )
                    )
                }
                if (workNotesT > 7.5f) goClip(if (workActive) pickWorkClip(snow) else PetClip.IDLE, rim, snow)
            }
            PetClip.WORK_CARRY -> {
                // 干活形态（无雪也能演！）：头顶发光能量晶块在输入框上沿兴冲冲来回搬砖！
                workCarryT += dt
                workCarryHopPhase += dt * 4.5f
                val done = waddleStep(workCarryDir, 44f, dt, 2.3f)
                ptYaw = faceYaw(workCarryDir, 0.30f)
                ptRoll = leanRoll(workCarryDir, 0.07f)
                ptPitch = nodPitch(-0.08f)
                ptPuff = 0.08f
                clipEase = 6f
                val reached = (workCarryDir > 0 && x >= rim.inputRight - 28f * d) || (workCarryDir < 0 && x <= rim.inputLeft + 28f * d)
                if (reached) {
                    workCarryDir = -workCarryDir
                    if (grounded) { vyDp = -72f; vSquash -= 0.9f }
                    repeat(3) {
                        musicNotes.add(MusicNoteItem(x, y - 22f * d, randRange(-14f, 14f), -randRange(16f, 28f), 2, Color(0xFF7DD3FC), randRange(3.2f, 4.8f), 0f, 0.85f))
                    }
                }
                if (done && workCarryT > 7.8f) goClip(if (workActive) pickWorkClip(snow) else PetClip.IDLE, rim, snow)
            }
            PetClip.STAR_FLIP_HOP -> {
                // 全天候无雪萌动作 1：原地蓄力蹲扁 → 丝滑 360° 空中后空翻 → 软糯落地 Q 弹撒星！
                flipT += dt
                val ft = flipT
                when {
                    ft < 0.45f -> {
                        val u = smoothStep01(ft / 0.45f)
                        ptStretchBias = 0.28f * u
                        ptLiftDp = -2.8f * u
                        ptPuff = 0.22f * u
                        ptPitch = nodPitch(0.16f * u)
                        clipEase = 8f
                    }
                    ft < 1.18f -> {
                        val u = (ft - 0.45f) / 0.73f
                        if (!flipJumped) {
                            flipJumped = true
                            vSquash -= 2.0f
                        }
                        ptLiftDp = sin(u * PI.toFloat()) * 32f
                        ptRoll = flipDir * (u * PI.toFloat() * 2f)
                        ptYaw = flipDir * 0.25f * sin(u * PI.toFloat())
                        ptStretchBias = -0.14f * sin(u * PI.toFloat())
                        ptPuff = 0.14f
                        clipEase = 22f
                    }
                    ft < 1.85f -> {
                        if (!flipLanded) {
                            flipLanded = true
                            roll = 0f
                            vSquash += 2.2f
                            repeat(5) { k ->
                                musicNotes.add(MusicNoteItem(x + randRange(-10f, 10f) * d, y - 6f * d, randRange(-26f, 26f), -randRange(18f, 38f), 2, if (k % 2 == 0) Color(0xFFFFDF7E) else Color(0xFFF9A8D4), randRange(3.4f, 5.2f), 0f, 0.95f))
                            }
                        }
                        ptLiftDp = 0f; ptRoll = -0.04f; ptPuff = 0.06f; clipEase = 6f
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.STAR_CHASE_SPARK -> {
                // 全天候无雪萌动作 2：像小猫追激光笔一样追着调皮小星光满框扑腾，最后纵身扑住炸出星尘！
                sparkT += dt
                val st = sparkT
                when {
                    st < 3.4f -> {
                        sparkX = approach(sparkX, sparkTargetX, 3.2f, dt)
                        sparkY = approach(sparkY, sparkTargetY + sin(st * 7.5f) * 5f * d, 4.5f, dt)
                        if (abs(sparkX - sparkTargetX) < 12f * d) {
                            val nextSide = if (sparkX > rim.inputLeft + rim.span * 0.5f) -1 else 1
                            sparkTargetX = clampRimX(rim.inputLeft + rim.span * (0.5f + nextSide * randRange(0.18f, 0.40f)), rim, 20f)
                            sparkTargetY = rim.inputTop - randRange(22f, 38f) * d
                        }
                        val dx = sparkX - x
                        val chaseDir = if (dx >= 0f) 1 else -1
                        if (abs(dx) > 10f * d) {
                            waddleStep(chaseDir, 72f, dt, 3.1f)
                        }
                        ptYaw = faceYaw(chaseDir, 0.36f)
                        ptPitch = nodPitch(-0.24f)
                        ptRoll = leanRoll(chaseDir, 0.20f)
                        ptPuff = 0.10f
                        clipEase = 8f
                    }
                    st < 4.15f -> {
                        val u = smoothStep01((st - 3.4f) / 0.75f)
                        val pDir = if (sparkX >= x) 1 else -1
                        x = approach(x, sparkX, 7.5f, dt)
                        ptLiftDp = sin(u * PI.toFloat()) * 24f
                        ptYaw = faceYaw(pDir, 0.22f)
                        ptPitch = nodPitch(-0.20f * (1f - u))
                        ptRoll = leanRoll(pDir, 0.24f * sin(u * PI.toFloat()))
                        clipEase = 12f
                        if (!sparkCaught && u > 0.45f) {
                            sparkCaught = true
                            vSquash -= 1.6f
                            val cols = arrayOf(Color(0xFFFFE57F), Color(0xFFF9A8D4), Color(0xFF7DD3FC))
                            repeat(8) { k ->
                                musicNotes.add(MusicNoteItem(sparkX, sparkY, randRange(-36f, 36f), -randRange(16f, 48f), 2, cols[k % cols.size], randRange(3.6f, 5.8f), 0f, 1.15f))
                            }
                        }
                    }
                    st < 4.85f -> {
                        ptLiftDp = 0f; ptPuff = 0.14f; ptRoll = 0.08f * sin((st - 4.15f) * 14f); clipEase = 6f
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
            PetClip.STAR_BALLET_SPIN -> {
                // v4.4 取消拉长：保持原本圆润饱满的 QQ 糖身材原地优雅高速 3D 转圈圈，停下来微晕轻晃两下！
                balletT += dt
                val bt = balletT
                when {
                    bt < 0.28f -> {
                        val u = smoothStep01(bt / 0.28f)
                        ptLiftDp = 1.6f * u
                        ptPuff = 0.06f
                        clipEase = 7f
                    }
                    bt < 2.15f -> {
                        val u = (bt - 0.28f) / 1.87f
                        val spinEnv = sin(u * PI.toFloat())
                        ptLiftDp = 2.0f + 1.4f * spinEnv
                        ptYaw = balletDir * (u * PI.toFloat() * 6f)
                        ptRoll = 0.05f * sin(u * 12f)
                        ptPitch = nodPitch(-0.06f)
                        ptPuff = 0.06f
                        clipEase = 24f
                        if (Random.nextFloat() < 0.20f) {
                            musicNotes.add(MusicNoteItem(x + randRange(-14f, 14f) * d, y + randRange(-10f, 6f) * d, randRange(-14f, 14f), -randRange(14f, 24f), 2, Color(0xFFFFE79A), randRange(2.8f, 4.4f), 0f, 0.75f))
                        }
                    }
                    bt < 3.30f -> {
                        if (bt - dt < 2.15f) { yaw = 0f; vSquash += 1.0f }
                        val du = (bt - 2.15f) / 1.15f
                        val dizzy = (1f - du)
                        ptLiftDp = 0f
                        ptRoll = 0.22f * sin(du * PI.toFloat() * 3.5f) * dizzy
                        ptYaw = 0.18f * cos(du * PI.toFloat() * 3.5f) * dizzy
                        ptPuff = 0.12f * dizzy
                        clipEase = 7f
                    }
                    else -> goClip(PetClip.IDLE, rim, snow)
                }
            }
        }
    }

    private fun updateRimSnowballs(dt: Float, rim: InputRimGeometry, snow: SeasonalSnowFieldState?) {
        val d = rim.density
        val edgeL = rim.inputLeft + 2f * d
        val edgeR = rim.inputRight - 2f * d
        fun groundFor(bx: Float, rDp: Float): Float = rim.inputTop - (snow?.getDriftHeightPxAtX(bx, rim) ?: 0f) * 0.5f - rDp * 0.9f * d

        for (i in rimSnowballs.lastIndex downTo 0) {
            val b = rimSnowballs[i]
            b.age += dt
            when (b.mode) {
                SnowballMode.PUSHED -> {
                    val nx = x + moveDir * (STAR_RADIUS_DP * 0.56f + b.rDp * 0.92f) * d
                    val dx = nx - b.x
                    b.x = nx
                    b.rot += dx / max(1.4f * d, b.rDp * d)
                    val nX = (b.x - rim.inputLeft) / rim.span
                    if (snow != null && nX in 0.02f..0.98f && abs(dx) > 0.01f) {
                        val idx = (nX * (SeasonalSnowFieldState.DRIFT_BINS - 1)).roundToInt().coerceIn(0, SeasonalSnowFieldState.DRIFT_BINS - 1)
                        val avail = snow.snowBins[idx] - 0.5f
                        if (avail > 0f) {
                            val take = min(avail, abs(dx / d) * 0.22f)
                            snow.snowBins[idx] -= take
                            b.rDp = min(8.8f, sqrt(b.rDp * b.rDp + take * 3.2f))
                        } else {
                            b.rDp = min(8.8f, b.rDp + abs(dx / d) * 0.01f)
                        }
                    }
                    // 手搓雪球微不规则轮廓随滚动轻微起伏 + 球底向后搓起细雪末
                    val bumpPx = abs(sin(b.rot * 2f + b.seed)) * min(0.60f, b.rDp * 0.085f) * d
                    b.y = groundFor(b.x, b.rDp) - bumpPx
                    if (abs(dx) > 0.14f * d && Random.nextFloat() < 0.24f) {
                        spawnSnowGrit(b.x - moveDir * b.rDp * 0.45f * d, b.y + b.rDp * 0.72f * d, moveDir.toFloat(), d, 1)
                    }
                    if ((moveDir > 0 && b.x > edgeR) || (moveDir < 0 && b.x < edgeL)) {
                        b.mode = SnowballMode.FALLING; b.vxDp = moveDir * 36f; b.vyDp = -14f
                    }
                }
                SnowballMode.TUMBLING -> {
                    val prevVy = b.vyDp
                    b.vyDp += GRAVITY_DP * dt
                    b.x += b.vxDp * dt * d
                    b.y += b.vyDp * dt * d
                    b.rot += (b.vxDp * dt) / max(1.4f, b.rDp)
                    if (b.x < edgeL || b.x > edgeR) {
                        b.mode = SnowballMode.FALLING
                        val outDir = if (b.x < edgeL) -1f else 1f
                        b.vxDp = outDir * max(26f, abs(b.vxDp))
                    } else {
                        val gy = groundFor(b.x, b.rDp)
                        if (b.y >= gy) {
                            // 落地闷实陷入软雪（绝不像乒乓球弹跳！）
                            val rollBump = if (abs(b.vxDp) > 5f) {
                                abs(sin(b.rot * 2.0f + b.seed)) * min(0.52f, b.rDp * 0.08f) * d
                            } else 0f
                            b.y = gy - rollBump
                            if (prevVy > 52f) {
                                snow?.pressFootprintAt(b.x, rim)
                                spawnSnowGrit(b.x, gy + b.rDp * 0.65f * d, if (b.vxDp >= 0f) 1f else -1f, d, 2)
                            }
                            if (b.vyDp > 120f) b.vyDp *= -0.09f else b.vyDp = 0f
                            // 粗糙磨砂雪地阻力：带不规则雪团摩擦起伏 + 干摩擦刹停，不再丝滑溜冰
                            val roughDrag = (0.075f + 0.055f * abs(sin(b.rot * 1.9f + b.seed))).coerceIn(0.045f, 0.14f)
                            b.vxDp *= roughDrag.pow(dt)
                            val dryFric = 22f * dt
                            b.vxDp = if (abs(b.vxDp) <= dryFric) 0f else b.vxDp - sign(b.vxDp) * dryFric
                            if (abs(b.vxDp) > 9f) {
                                snow?.consumeSnowNear(b.x, 0.024f, rim)
                                if (Random.nextFloat() < min(0.42f, abs(b.vxDp) * 0.0052f)) {
                                    val dir = if (b.vxDp >= 0f) 1f else -1f
                                    spawnSnowGrit(b.x - dir * b.rDp * 0.45f * d, gy + b.rDp * 0.72f * d, dir, d, 1)
                                }
                            }
                            if (abs(b.vxDp) < 4.5f && b.vyDp == 0f) {
                                b.vxDp = 0f
                                b.mode = SnowballMode.RESTING
                                b.age = 0f
                            }
                        }
                    }
                }
                SnowballMode.RESTING -> {
                    if (b.x < edgeL || b.x > edgeR) {
                        b.mode = SnowballMode.FALLING; b.vxDp = (if (b.x < edgeL) -1f else 1f) * 26f; b.vyDp = -6f
                    } else {
                        b.y = groundFor(b.x, b.rDp)
                    }
                }
                SnowballMode.STATIC -> {
                    val below = b.below
                    if (below != null) {
                        if (rimSnowballs.contains(below)) {
                            b.y = below.y - (below.rDp + b.rDp) * 0.86f * d
                        } else {
                            b.below = null; b.mode = SnowballMode.TUMBLING; b.vxDp = randRange(-12f, 12f); b.vyDp = 0f
                        }
                    } else if (b.x < edgeL || b.x > edgeR) {
                        b.mode = SnowballMode.FALLING; b.vxDp = (if (b.x < edgeL) -1f else 1f) * 26f; b.vyDp = -6f
                    } else {
                        b.y = groundFor(b.x, b.rDp)
                    }
                }
                SnowballMode.FALLING -> {
                    b.vyDp += GRAVITY_DP * dt
                    b.x += b.vxDp * dt * d
                    b.y += b.vyDp * dt * d
                    b.rot += (b.vxDp * dt) / max(1.5f, b.rDp)
                    if (b.y > rim.inputBottom - 8f * d) b.alpha -= dt * 2.2f
                    if (b.alpha <= 0f || b.y > rim.canvasHeight + 20f * d) rimSnowballs.removeAt(i)
                }
            }
        }

        // 碰撞 1：雪球保龄球连环撞飞
        for (i in rimSnowballs.indices) {
            val a = rimSnowballs[i]
            if (a.mode != SnowballMode.TUMBLING && a.mode != SnowballMode.PUSHED) continue
            for (j in rimSnowballs.indices) {
                if (i == j) continue
                val b = rimSnowballs[j]
                if (b.mode != SnowballMode.RESTING && b.mode != SnowballMode.STATIC) continue
                val dx = b.x - a.x; val dy = b.y - a.y
                val minDist = (a.rDp + b.rDp) * 0.92f * d
                if (dx * dx + dy * dy < minDist * minDist) {
                    val pushDir = when {
                        dx != 0f -> sign(dx)
                        a.vxDp != 0f -> sign(a.vxDp)
                        else -> moveDir.toFloat()
                    }
                    b.below = null; b.mode = SnowballMode.TUMBLING
                    b.vxDp = pushDir * max(55f, abs(if (a.vxDp != 0f) a.vxDp else 45f) * 0.85f)
                    b.vyDp = -randRange(28f, 62f)
                    spawnSnowSpray((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f, d, 3)
                }
            }
        }

        // 碰撞 2：拖拽 / 冲刺铲雪 / 肚皮滑冰撞飞雪球与雪人
        val starCanKnock = dragging ||
            (clip == PetClip.SNOW_PUSH_MISCHIEF && mischiefPhase == 1) ||
            (clip == PetClip.BELLY_SLIDE && slidePhase == 1)
        if (starCanKnock) {
            val spdX = if (dragging) dragVxDp * 28f else vxDp
            for (b in rimSnowballs) {
                if (b.mode != SnowballMode.RESTING && b.mode != SnowballMode.STATIC) continue
                val dx = b.x - x; val dy = b.y - y
                val hitR = (STAR_RADIUS_DP * 0.68f + b.rDp) * d
                if (dx * dx + dy * dy < hitR * hitR) {
                    val dir = if (spdX != 0f) sign(spdX) else (if (dx >= 0f) 1f else -1f)
                    b.below = null; b.mode = SnowballMode.TUMBLING
                    b.vxDp = dir * max(68f, abs(spdX) * 1.15f)
                    b.vyDp = -randRange(35f, 75f)
                    vSquash += 0.7f
                    spawnSnowSpray(b.x, b.y, d, 4)
                }
            }
            if (dragging && abs(dragVxDp) > 3.5f && snowman.active && snowman.build >= 0.9f) {
                if (abs(snowman.x - x) < (STAR_RADIUS_DP * 0.8f + 9f) * d && abs((rim.inputTop - 10f * d) - y) < 26f * d) {
                    val dir = if (dragVxDp >= 0f) 1f else -1f
                    snowman.active = false
                    rimSnowballs.add(RimSnowball(snowman.x, rim.inputTop - 8f * d, dir * 75f, -35f, 8.4f, 0f, 1f, SnowballMode.TUMBLING))
                    rimSnowballs.add(RimSnowball(snowman.x, rim.inputTop - 20f * d, dir * 98f, -68f, 6.1f, 0.4f, 1f, SnowballMode.TUMBLING))
                    spawnSnowSpray(snowman.x, rim.inputTop - 12f * d, d, 8)
                }
            }
        }
    }

    private fun updateAuxEffects(dt: Float, rim: InputRimGeometry) {
        val d = rim.density
        hideDepth = approach(
            hideDepth,
            if (clip == PetClip.SNOW_HIDE_PEEK && (hidePhase == 0 || hidePhase == 1 || (hidePhase == 2 && hideT < 0.62f))) 1f else 0f,
            5.5f, dt
        )
        for (i in pcSnowballs.lastIndex downTo 0) {
            val sb = pcSnowballs[i]
            sb.p += dt / 0.34f
            if (sb.p >= 1f) {
                pcFire = max(0f, pcFire - 0.38f)
                spawnSnowSpray(sb.tx, sb.ty, d, 7)
                pcSmokes.add(PcSmoke(sb.tx + randRange(-5f, 5f) * d, sb.ty - 6f * d, randRange(-6f, 6f), -randRange(16f, 26f), 4.5f, 0f, true))
                pcSnowballs.removeAt(i)
            }
        }
        for (i in flyingBalls.lastIndex downTo 0) {
            val fb = flyingBalls[i]
            fb.p += dt / 0.55f
            if (fb.p >= 1f) {
                splats.add(SnowSplat(fb.tx, fb.ty, 0f, randRange(-0.08f, 0.08f), 0.5f))
                spawnSnowSpray(fb.tx, fb.ty, d, 4)
                flyingBalls.removeAt(i)
            }
        }
        for (i in particles.lastIndex downTo 0) {
            val q = particles[i]
            q.x += q.vxDp * dt * d; q.y += q.vyDp * dt * d
            q.vyDp += 280f * dt
            q.life -= q.decay * dt
            if (q.life <= 0f) particles.removeAt(i)
        }
        for (i in splats.lastIndex downTo 0) {
            val sp = splats[i]
            sp.t += dt
            sp.scale = approach(sp.scale, 0.82f, 18f, dt)
            if (sp.t > 4.4f) splats.removeAt(i)
        }
        for (i in glassSmudges.lastIndex downTo 0) {
            val s = glassSmudges[i]
            s.t += dt
            if (s.t > 4.6f) glassSmudges.removeAt(i)
        }
        for (i in breathPuffs.lastIndex downTo 0) {
            val bp = breathPuffs[i]
            bp.t += dt
            if (bp.t < 0f) continue
            bp.x += bp.vxDp * dt * d; bp.y += bp.vyDp * dt * d
            bp.vxDp *= 0.4f.pow(dt); bp.vyDp *= 0.55f.pow(dt)
            bp.rDp += dt * 3.2f
            if (bp.t > 1.4f) breathPuffs.removeAt(i)
        }
        for (i in iceShards3D.lastIndex downTo 0) {
            val sh = iceShards3D[i]
            sh.vyDp += GRAVITY_DP * 0.85f * dt
            sh.x += sh.vxDp * dt * d; sh.y += sh.vyDp * dt * d
            sh.rot += sh.vrot * dt
            if (sh.y >= rim.inputTop - 2f * d && sh.vyDp > 0f && !sh.bounced) {
                sh.y = rim.inputTop - 2f * d; sh.vyDp *= -0.36f; sh.vxDp *= 0.65f; sh.bounced = true
            }
            sh.life -= dt * 1.15f
            if (sh.life <= 0f) iceShards3D.removeAt(i)
        }
        for (i in musicNotes.lastIndex downTo 0) {
            val mn = musicNotes[i]
            mn.t += dt
            if (mn.t >= mn.maxT) { musicNotes.removeAt(i); continue }
            mn.x += (mn.vxDp * dt + sin(mn.t * 5f + i) * 0.18f) * d
            mn.y += mn.vyDp * dt * d
            mn.vyDp *= 0.75f.pow(dt)
        }
        for (i in pcSmokes.lastIndex downTo 0) {
            val sm = pcSmokes[i]
            sm.t += dt
            if (sm.t > 1.35f) { pcSmokes.removeAt(i); continue }
            sm.x += (sm.vxDp * dt + sin(sm.t * 4f + i) * 0.15f) * d
            sm.y += sm.vyDp * dt * d
            sm.rDp += dt * 4.5f
        }
        for (i in workNotes.lastIndex downTo 0) {
            val wn = workNotes[i]
            wn.t += dt
            if (wn.t >= wn.maxT) { workNotes.removeAt(i); continue }
            wn.x += (wn.vxDp * dt + sin(wn.t * 5.2f + i) * 0.20f) * d
            wn.y += wn.vyDp * dt * d
            wn.vyDp *= 0.80f.pow(dt)
            wn.rot += sin(wn.t * 4f + i) * 0.45f * dt
        }
    }

    private fun build3DSnowballGreeting(text: String, rim: InputRimGeometry): List<CnySnowBall> {
        val cw = 228; val ch = 54
        val bmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
        val fm = paint.fontMetrics
        val baseline = ch * 0.54f - (fm.ascent + fm.descent) * 0.5f
        val gap = cw.toFloat() / text.length
        for (i in text.indices) {
            c.drawText(text[i].toString(), gap * (i + 0.5f), baseline, paint)
        }
        val pixels = IntArray(cw * ch)
        bmp.getPixels(pixels, 0, cw, 0, 0, cw, ch)
        bmp.recycle()

        val d = rim.density
        val targetW = min(rim.span * 0.76f, 224f * d)
        val scale = targetW / cw.toFloat()
        val startX = rim.inputLeft + (rim.span - targetW) * 0.42f
        val topY = rim.inputTop - ch * scale - 2f * d
        val rng = Random(1337)
        val list = ArrayList<CnySnowBall>(120)
        var gx = 2f
        while (gx < cw - 2) {
            var gy = 2f
            while (gy < ch - 2) {
                val ix = gx.roundToInt(); val iy = gy.roundToInt()
                val alpha = (pixels[iy * cw + ix] ushr 24) and 0xFF
                if (alpha > 120) {
                    val rDp = 2.05f + rng.nextFloat() * 1.30f
                    list.add(
                        CnySnowBall(
                            x = startX + gx * scale + (rng.nextFloat() - 0.5f) * 0.9f * d,
                            y = topY + gy * scale + (rng.nextFloat() - 0.5f) * 0.9f * d,
                            rDp = rDp,
                            rot = rng.nextFloat() * 6.28f,
                            revealAt = 0.08f + (gx / cw) * 2.15f + rng.nextFloat() * 0.10f,
                            fallDelay = rng.nextFloat() * 0.30f,
                            fallVxDp = (rng.nextFloat() - 0.5f) * 16f
                        )
                    )
                }
                gy += 4.6f
            }
            gx += 4.6f
        }
        return list
    }

    /**
     * 绘制完整 3D 小四角星世界（含前景厚积雪遮挡层）
     */
    fun drawPetWorld(
        scope: DrawScope,
        rim: InputRimGeometry,
        snow: SeasonalSnowFieldState?,
        snowEnabled: Boolean,
        snowOpacity: Float,
        snowCustomHex: String?,
        isDark: Boolean,
        accentColor: Color,
        themeModeStar: Boolean,
        agslShader: Any?,
        agslPaint: AndroidPaint?,
        snowballShader: Any? = null,
        snowballPaint: AndroidPaint? = null
    ) {
        if (!rim.valid || x < 0f) return
        activeSnowballShader = snowballShader
        activeSnowballPaint = snowballPaint
        val d = rim.density
        val snowPalette = resolveSnowPalette(isDark, snowCustomHex)

        // 1. 3D 体积小雪人
        if (snowman.active) draw3DSnowman(scope, rim, snow, isDark, accentColor, snowPalette)

        // 2. 持久 3D 磨砂雪球 & 正在垒的雪塔
        for (b in rimSnowballs) {
            val sh = b.mode != SnowballMode.FALLING && !(b.mode == SnowballMode.STATIC && b.below != null)
            draw3DVolumetricSnowball(scope, b.x, b.y, b.rDp * d, b.hasBug, b.rot, b.alpha, sh, isDark, snowPalette, b.seed)
        }
        if (tower.isNotEmpty()) {
            val lay = towerLayout(rim, snow)
            for (i in lay.indices) {
                val (bx, by, tb) = lay[i]
                draw3DVolumetricSnowball(scope, bx, by, tb.rDp * d, false, tb.rot, 1f, i == 0, isDark, snowPalette, tb.rot)
            }
        }

        // 3. 偷铲雪崩冲刺时身前拱起的蓬松雪堆
        if (clip == PetClip.SNOW_PUSH_MISCHIEF && mischiefPhase == 1 && mischiefPile > 0.05f) {
            val px = x + mischiefDir * (STAR_RADIUS_DP * 0.62f + 5f * mischiefPile) * d
            val py = rim.inputTop - (snow?.getDriftHeightPxAtX(px, rim) ?: 0f) * 0.45f
            draw3DVolumetricSnowball(scope, px, py - 4.2f * mischiefPile * d, 5.4f * mischiefPile * d, false, stateTime * 4f * mischiefDir, 0.98f, true, isDark, snowPalette, 1.1f)
            draw3DVolumetricSnowball(scope, px + mischiefDir * 4.5f * mischiefPile * d, py - 2.6f * mischiefPile * d, 4.0f * mischiefPile * d, false, -stateTime * 3f * mischiefDir, 0.96f, false, isDark, snowPalette, 2.7f)
        }

        // 3.5 圣诞剧场：3D 磨砂雾松小雪树（严格裁剪在输入框顶边之上 + 倒地底座顺势抬高，绝不穿模输入框！） & 立体蓬松松枝花环 & 迷你复古胡桃木雪橇
        if (clip == PetClip.XMAS_TREE_TOPPER && treeBuild > 0.02f) {
            val liftBase = sin(abs(treeTilt)) * 12.5f * d
            val ty = rim.inputTop - (snow?.getDriftHeightPxAtX(treeX, rim) ?: 0f) * 0.35f - liftBase
            scope.clipRect(left = 0f, top = 0f, right = scope.size.width, bottom = rim.inputTop + 0.5f * d) {
                draw3DFrostedXmasTree(this, treeX, ty, d, treeBuild, treeLit, treeTilt, isDark, snowPalette)
            }
            for (o in treeOrnaments) {
                val a = clamp01(o.life)
                val rPx = o.rDp * d
                scope.drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.White.copy(alpha = 0.92f * a),
                            0.45f to o.color.copy(alpha = a),
                            1f to Color(0xFF7A2030).copy(alpha = a)
                        ),
                        center = Offset(o.x - rPx * 0.3f, o.y - rPx * 0.3f),
                        radius = max(1f, rPx * 1.1f)
                    ),
                    radius = rPx,
                    center = Offset(o.x, o.y)
                )
            }
        }
        val wreathCy = rim.inputTop - 36f * d
        val wreathR = 25f * d
        val wreathActive = (clip == PetClip.XMAS_WREATH_PEEK && wreathBuild > 0.02f)
        val starInFrontOfWreath = wreathActive && wreathT >= 2.75f
        if (wreathActive) {
            drawPlushChristmasWreath(scope, wreathX, wreathCy, wreathR, wreathBuild, wreathTilt, isFront = false, isDark = isDark)
            if (starInFrontOfWreath) {
                drawPlushChristmasWreath(scope, wreathX, wreathCy, wreathR, wreathBuild, wreathTilt, isFront = true, isDark = isDark)
            }
        }
        if (clip == PetClip.XMAS_SLED_DASH) {
            val sledAlpha = when (sledPhase) {
                0 -> smoothStep01(sledT / 0.35f)
                1 -> 1f
                else -> smoothStep01((1.65f - sledT) / 0.55f)
            }
            if (sledAlpha > 0.02f) {
                val syBase = rim.inputTop - (snow?.getDriftHeightPxAtX(x, rim) ?: 0f) * 0.35f
                draw3DMiniWoodSled(scope, x, syBase, sledDir, d, sledAlpha, hasCargo = !sledDumped, isDark = isDark, palette = snowPalette)
            }
        }
        if (clip == PetClip.XMAS_TREE_TOPPER && treeLit > 0.05f) {
            // 坐上树尖点亮瞬间：四角星周身泛起温润香槟金星芒光晕
            val haloR = STAR_RADIUS_DP * (2.25f + 0.25f * sin(stateTime * 5.2f)) * d
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to Color(0xFFFFE79A).copy(alpha = 0.52f * treeLit),
                        0.48f to Color(0xFFFFCF72).copy(alpha = 0.22f * treeLit),
                        1f to Color.Transparent
                    ),
                    center = Offset(x, y),
                    radius = max(1f, haloR)
                ),
                radius = haloR,
                center = Offset(x, y)
            )
        }

        // 4. 3D QQ 糖四角星本体（Android 13+ 全硬件 AGSL 光线步进 / 低版本优雅 2D 降级）
        val sx = max(0.68f, 1f + squash + stretchBias)
        val sy = 1f / sx
        val drawStarBlock: DrawScope.() -> Unit = {
            drawGummyStar(
                scope = this,
                cx = x,
                cy = y,
                radiusPx = STAR_RADIUS_DP * d,
                yawVal = yaw + ovYaw + rawYaw,
                pitchVal = pitch + ovPitch,
                rollVal = roll + ovRoll + rawRoll,
                puffVal = puff,
                sx = sx,
                sy = sy,
                isDark = isDark,
                accentColor = accentColor,
                themeModeStar = themeModeStar,
                snowPalette = snowPalette,
                agslShader = agslShader,
                agslPaint = agslPaint
            )
            // Android 13+ 已直接由 GUMMY_STAR_AGSL 真 3D SDF 光线步进渲染小巧毛绒圣诞帽（真实 3D 立体包裹+遮挡+接触阴影）；
            // 仅在 API < 33 低版本降级分支绘制精巧缩小版 2D 毛绒帽兜底！
            if (hatBlend > 0.05f && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || agslShader !is RuntimeShader || agslPaint == null)) {
                val effRoll = roll + ovRoll + rawRoll
                val effYaw = yaw + ovYaw + rawYaw
                val topOffR = STAR_RADIUS_DP * (0.52f - puff * 0.05f) * sy * d
                val hx = x + sin(effRoll) * topOffR + effYaw * 2.2f * d
                val hy = y - cos(effRoll) * topOffR
                draw3DVelvetSantaHat(
                    scope = this,
                    hx = hx,
                    hy = hy,
                    rollRad = effRoll,
                    pomAngle = hatPomAngle,
                    d = d * 0.62f * hatBlend,
                    isDark = isDark,
                    accentColor = accentColor,
                    themeModeStar = themeModeStar,
                    palette = snowPalette
                )
            }
        }
        if (hideDepth > 0.02f) {
            scope.clipRect(left = 0f, top = 0f, right = rim.canvasWidth, bottom = rim.inputTop + 0.5f * d) {
                drawStarBlock()
            }
        } else if (wreathActive && wreathT < 1.85f) {
            val clipR = wreathR * 0.92f * wreathBuild
            val holePath = Path().apply {
                addOval(Rect(wreathX - clipR, wreathCy - clipR, wreathX + clipR, wreathCy + clipR))
            }
            scope.clipPath(holePath) {
                drawStarBlock()
            }
        } else {
            scope.drawStarBlock()
        }
        if (wreathActive && !starInFrontOfWreath) {
            // 钻洞中：前景下沿松枝 + 红果 + 精致缩小版蝴蝶结盖到星星下半身前面，真·立体钻洞！
            drawPlushChristmasWreath(scope, wreathX, wreathCy, wreathR, wreathBuild, wreathTilt, isFront = true, isDark = isDark)
        }

        // 4.5 圣诞剧场：拆 3D 奶油金丝带礼盒 & 魔丸弹出 bug 磨砂雪球
        if (clip == PetClip.XMAS_GIFT_BOX) {
            val boxAlpha = smoothStep01(giftT / 0.30f) * smoothStep01((5.65f - giftT) / 0.45f)
            if (boxAlpha > 0.02f) {
                val gy = rim.inputTop - (snow?.getDriftHeightPxAtX(giftX, rim) ?: 0f) * 0.35f
                val shake = if (!giftOpened && giftT in 1.45f..2.45f) sin(giftT * 36f) * 1.1f * d else 0f
                draw3DXmasGiftBox(
                    scope = scope,
                    cx = giftX + shake,
                    baseY = gy,
                    d = d,
                    alpha = boxAlpha,
                    opened = giftOpened,
                    lidX = giftLidX,
                    lidY = giftLidY,
                    lidRot = giftLidRot,
                    isDark = isDark,
                    accentColor = accentColor,
                    palette = snowPalette
                )
                // 魔丸彩蛋路线：礼盒弹出一颗带 bug 刻痕的 3D 雪球直飞砸向小星正脸！
                if (giftOpened && giftIsBug && !giftBugHit) {
                    val p = clamp01((giftT - 2.45f) / 0.42f)
                    val bx = giftX + (x - giftX) * p
                    val by = (gy - 14f * d) + ((y - 2f * d) - (gy - 14f * d)) * p - sin(p * PI.toFloat()) * 14f * d
                    draw3DVolumetricSnowball(scope, bx, by, (6.0f + p * 0.9f) * d, true, p * 5.2f, 1f, false, isDark, snowPalette, 2.1f)
                }
            }
        }

        // 5. 犯困瘫成扁团 / 结冰第 1 幕的晶莹透蓝 3D 瞌睡鼻涕泡
        val inNapBubble = clip == PetClip.MOCHI_YAWN_NAP && napT in 1.45f..5.35f
        val inFreezeBubble = clip == PetClip.FROZEN && freezeT in 0.80f..3.45f
        if (inNapBubble || inFreezeBubble) {
            val bt = if (inNapBubble) napT - 1.45f else freezeT - 0.80f
            val dur = if (inNapBubble) (5.35f - 1.45f) else (3.45f - 0.80f)
            val grow = smoothStep01(bt / 0.50f) * smoothStep01((dur - bt) / 0.55f)
            val br = (5.4f + 2.2f * (0.5f + 0.5f * sin(bt * 2.2f))) * grow * d
            if (br > 0.5f * d) {
                val bx = x - 11.5f * d - br * 0.55f
                val by = y - 2.5f * d - br * 0.30f
                val bg = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to Color(0xDBF8FDFF),
                        0.55f to Color(0x9EB0E0FF),
                        0.88f to Color(0xBD86C6FA),
                        1f to Color(0xE0CEEEFF)
                    ),
                    center = Offset(bx - br * 0.28f, by - br * 0.28f),
                    radius = br
                )
                scope.drawCircle(brush = bg, radius = br, center = Offset(bx, by))
                scope.drawCircle(color = Color.White.copy(alpha = 0.92f), radius = br * 0.22f, center = Offset(bx - br * 0.34f, by - br * 0.34f))
            }
        }

        // 6. 电脑着火灭火 3D 道具与问号/灵光星
        if (clip == PetClip.PC_FIRE_WORK) {
            val sc = smoothStep01(pcT / 0.35f) * smoothStep01((11.7f - pcT) / 0.35f)
            if (sc > 0.02f) {
                val py = rim.inputTop - (snow?.getDriftHeightPxAtX(pcX, rim) ?: 0f) * 0.35f
                draw3DMiniComputer(scope, pcX, py, pcSide, sc, d, pcFire, pcSuccess, isDark)
            }
            for (sb in pcSnowballs) {
                val bx = sb.sx + (sb.tx - sb.sx) * sb.p
                val by = sb.sy + (sb.ty - sb.sy) * sb.p - sin(sb.p * PI.toFloat()) * 18f * d
                if (snowEnabled) {
                    draw3DVolumetricSnowball(scope, bx, by, 5.2f * d, false, sb.p * 8f, 1f, false, isDark, snowPalette, 1.9f)
                } else {
                    // 无雪模式：发射冰蓝小星风团去扑灭小电脑火苗！
                    scope.drawCircle(
                        Brush.radialGradient(listOf(Color(0xFFE0F7FF), Color(0xFF7DD3FC).copy(alpha = 0.72f), Color.Transparent), Offset(bx, by), 7.5f * d),
                        radius = 7.5f * d, center = Offset(bx, by)
                    )
                    drawSparkStar(scope, bx, by, 4.8f * d, Color(0xFFFFFFFF).copy(alpha = 0.92f))
                }
            }
            when {
                pcT in 0.35f..2.35f -> {
                    val a = smoothStep01((pcT - 0.35f) / 0.25f) * smoothStep01((2.35f - pcT) / 0.25f)
                    drawTextProp(scope, "?", x, y - (25f + sin(stateTime * 4f) * 1.5f) * d, 15f * d, Color(0xFF3B82F6).copy(alpha = a), bold = true)
                }
                pcT in 2.35f..3.45f -> {
                    val a = smoothStep01((pcT - 2.35f) / 0.18f) * smoothStep01((3.45f - pcT) / 0.20f)
                    drawSparkStar(scope, x, y - 26f * d, 8f * d * (1f + 0.14f * sin(stateTime * 16f)), Color(0xFFFDE047).copy(alpha = a))
                }
                pcT in 7.9f..9.6f -> {
                    val a = smoothStep01((pcT - 7.9f) / 0.25f) * smoothStep01((9.6f - pcT) / 0.25f)
                    drawTextProp(scope, "?", x, y - (25f + sin(stateTime * 3.5f) * 1.5f) * d, 14.5f * d, Color(0xFF3B82F6).copy(alpha = a), bold = true)
                }
            }
        }

        // 7. 萌汗滴结冰掉落
        if (clip == PetClip.FROZEN_SWEAT_DROP) {
            sweatDrop?.let { if (it.alpha > 0.02f) draw3DFrozenSweatDrop(scope, it, d) }
        }

        // 8. 酷酷 3D 反光小墨镜 (I don't care)
        if (clip == PetClip.COOL_SHADES) {
            val enter = smoothStep01(shadesT / 0.38f)
            val exit = smoothStep01((4.2f - shadesT) / 0.35f)
            val dropY = ((1f - enter) * -18f + (1f - exit) * -14f) * d
            val a = min(enter, exit)
            if (a > 0.02f) {
                draw3DCoolShades(scope, x + (yaw + ovYaw) * 6f * d, y - 2.5f * d + dropY, roll + ovRoll, d, a)
            }
        }

        // 9. 春节限定 3D 大小不一小雪团堆「新年快乐」
        if (clip == PetClip.CNY_SNOW_TEXT && cnyBalls.isNotEmpty()) {
            draw3DSnowballGreeting(scope, cnyBalls, cnyT, rim, isDark, snowPalette)
        }

        // 10. 日常提问 Emmm... & 玄学占卜星尘 & 钻雪前景雪窝
        if (clip == PetClip.CURIOUS_PONDER) {
            val a = smoothStep01(clipTime / 0.3f) * smoothStep01((2.6f - clipTime) / 0.35f)
            if (a > 0.02f) {
                drawTextProp(scope, "Emmm...", x + 2f * d, y - (24f + sin(stateTime * 3f) * 1.2f) * d, 10f * d, (if (isDark) Color(0xFFE8D8D0) else Color(0xFF4A5B70)).copy(alpha = a * 0.72f), bold = true, italic = true)
            }
        }
        if (clip == PetClip.MYSTIC_DIVINE) {
            val env = bell(clipTime, 0f, 3.2f)
            val cols = arrayOf(Color(0xFFFFD54F), Color(0xFF7CE7FF), Color(0xFFFF8FB1))
            repeat(3) { k ->
                val ang = stateTime * 2.8f + (k * PI.toFloat() * 2f) / 3f
                scope.drawCircle(cols[k].copy(alpha = 0.85f * env), radius = 2.0f * d, center = Offset(x + cos(ang) * 23f * d, y + sin(ang) * 8f * d))
            }
        }
        if (hideDepth > 0.03f) {
            val base = rim.inputTop - (snow?.getDriftHeightPxAtX(x, rim) ?: 0f) * 0.3f
            draw3DVolumetricSnowball(scope, x - 9.5f * d, base - 2.4f * d, 5.6f * hideDepth * d, false, 0.2f, hideDepth * 0.98f, false, isDark, snowPalette, 0.4f)
            draw3DVolumetricSnowball(scope, x + 9.5f * d, base - 2.2f * d, 5.4f * hideDepth * d, false, -0.3f, hideDepth * 0.98f, false, isDark, snowPalette, 1.8f)
            draw3DVolumetricSnowball(scope, x - 3.5f * d, base - 3.2f * d, 6.8f * hideDepth * d, false, 0.1f, hideDepth * 0.99f, false, isDark, snowPalette, 3.1f)
            draw3DVolumetricSnowball(scope, x + 3.8f * d, base - 3.0f * d, 6.5f * hideDepth * d, false, -0.1f, hideDepth * 0.99f, false, isDark, snowPalette, 4.6f)
        }

        // 11. 前景厚积雪遮挡层（当飘雪开启且雪厚起来时，自然温柔漫过绿色小脚尖！）
        if (snowEnabled && snow != null) {
            snow.drawForegroundSnowLip(scope, rim, isDark, snowOpacity, snowCustomHex)
        }

        // 12. 杂耍雪球、思考点、飞行 bug 雪球、雪沫、bug 3D 雪饼、玻璃呵气、哈欠白雾、破冰 3D 冰晶、音符与青烟
        juggleBall?.let { jb ->
            if (clip == PetClip.SNOWBALL_JUGGLE && jb.active) {
                draw3DVolumetricSnowball(scope, jb.x, jb.y, jb.rDp * d, false, jb.rot, 1f, false, isDark, snowPalette, 2.3f)
            }
        }
        if (clip == PetClip.THINKING) {
            when (thinkVariant) {
                0 -> {
                    // 形态 1：脑门正上方经典 12 瓣圆角菊花 Loading 转圈圈
                    drawLoadingSpinner(
                        scope = scope,
                        cx = x,
                        cy = y - STAR_RADIUS_DP * 1.24f * d * zoom,
                        outerR = 6.8f * d,
                        innerR = 3.3f * d,
                        strokeW = 1.55f * d,
                        timeSec = stateTime,
                        isDark = isDark
                    )
                }
                1 -> {
                    // 形态 2：极简暖光灵感小灯泡（脉冲呼吸微光 + “叮！”亮起放射光线！）
                    val dingPulse = clamp01(1f - abs(clipTime - (thinkBulbDingAt - 3.1f)) / 0.55f)
                    drawThinkingLightbulb(
                        scope = scope,
                        cx = x + sin(roll) * 6f * d,
                        cy = y - STAR_RADIUS_DP * 1.38f * d * zoom + sin(stateTime * 3.2f) * 1.4f * d,
                        d = d,
                        glow = 0.58f + 0.24f * sin(stateTime * 4.5f) + 0.35f * dingPulse,
                        isDark = isDark
                    )
                }
                else -> {
                    // 形态 3：离地微悬浮 + 3 颗温柔流光 AI 小星粒绕轨旋转！
                    val orbCols = arrayOf(Color(0xFFFFE57F), Color(0xFF7DD3FC), Color(0xFFF9A8D4))
                    repeat(3) { k ->
                        val ang = stateTime * 2.5f + k * (PI.toFloat() * 2f / 3f)
                        val ox = x + cos(ang) * 24f * d
                        val oy = y + sin(ang) * 7.5f * d
                        val sz = (3.4f + 1.2f * sin(ang)) * d
                        drawSparkStar(scope, ox, oy, sz, orbCols[k].copy(alpha = 0.72f + 0.24f * sin(ang)))
                    }
                }
            }
        }
        // 干活新形态：漂浮迷你代码小便签 & 头顶搬运发光晶块 & 无雪追逐调皮小星光
        for (wn in workNotes) {
            val a = smoothStep01(wn.t / 0.22f) * smoothStep01((wn.maxT - wn.t) / 0.38f)
            if (a <= 0.02f) continue
            scope.withTransform({
                translate(wn.x, wn.y)
                rotate(wn.rot * 57.2958f, Offset.Zero)
            }) {
                val nw = 9.2f * d; val nh = 11.2f * d
                drawRoundRect(
                    color = (if (isDark) Color(0xFF1F2937) else Color.White).copy(alpha = 0.90f * a),
                    topLeft = Offset(-nw * 0.5f, -nh * 0.5f),
                    size = Size(nw, nh),
                    cornerRadius = CornerRadius(2.0f * d, 2.0f * d)
                )
                drawRoundRect(
                    color = wn.color.copy(alpha = 0.85f * a),
                    topLeft = Offset(-nw * 0.5f, -nh * 0.5f),
                    size = Size(nw, nh),
                    cornerRadius = CornerRadius(2.0f * d, 2.0f * d),
                    style = Stroke(width = 0.85f * d)
                )
                drawLine(wn.color.copy(alpha = 0.88f * a), Offset(-nw * 0.28f, -nh * 0.14f), Offset(nw * 0.28f, -nh * 0.14f), strokeWidth = 1.1f * d, cap = StrokeCap.Round)
                drawLine(wn.color.copy(alpha = 0.65f * a), Offset(-nw * 0.28f, nh * 0.16f), Offset(nw * 0.14f, nh * 0.16f), strokeWidth = 1.0f * d, cap = StrokeCap.Round)
            }
        }
        if (clip == PetClip.WORK_CARRY) {
            val bob = abs(sin(workCarryHopPhase)) * 2.2f * d
            val cxCube = x + workCarryDir * 2.5f * d
            val cyCube = y - STAR_RADIUS_DP * 1.18f * d * zoom - bob
            val cr = 5.4f * d
            scope.drawCircle(
                Brush.radialGradient(listOf(Color(0xFF7DD3FC).copy(alpha = 0.42f), Color.Transparent), Offset(cxCube, cyCube), cr * 2.0f),
                radius = cr * 2.0f, center = Offset(cxCube, cyCube)
            )
            val gem = Path().apply {
                moveTo(cxCube, cyCube - cr)
                lineTo(cxCube + cr * 0.88f, cyCube)
                lineTo(cxCube, cyCube + cr)
                lineTo(cxCube - cr * 0.88f, cyCube)
                close()
            }
            scope.drawPath(gem, Brush.linearGradient(listOf(Color(0xFFE0F7FF), Color(0xFF60A5FA), Color(0xFF3B82F6)), Offset(cxCube - cr, cyCube - cr), Offset(cxCube + cr, cyCube + cr)))
        }
        if (clip == PetClip.STAR_CHASE_SPARK && !sparkCaught) {
            val pulse = 0.82f + 0.24f * sin(stateTime * 14f)
            scope.drawCircle(
                Brush.radialGradient(listOf(Color(0xFFFFE58A).copy(alpha = 0.62f), Color(0xFFF9A8D4).copy(alpha = 0.22f), Color.Transparent), Offset(sparkX, sparkY), 10.5f * d * pulse),
                radius = 10.5f * d * pulse, center = Offset(sparkX, sparkY)
            )
            drawSparkStar(scope, sparkX, sparkY, 6.2f * d * pulse, Color(0xFFFFFCE0))
        }
        for (fb in flyingBalls) {
            val bx = fb.sx + (fb.tx - fb.sx) * fb.p
            val by = fb.sy + (fb.ty - fb.sy) * fb.p - sin(fb.p * PI.toFloat()) * 24f * d
            draw3DVolumetricSnowball(scope, bx, by, (6.6f + fb.p * 0.8f) * d, true, fb.p * 4.5f, 1f, false, isDark, snowPalette, 0.7f)
        }
        for (q in particles) {
            val r = q.sizeDp * d
            val b = Brush.radialGradient(
                listOf(snowPalette.bright.copy(alpha = q.life * 0.94f), snowPalette.shadow.copy(alpha = q.life * 0.84f)),
                center = Offset(q.x - r * 0.3f, q.y - r * 0.3f),
                radius = max(1f, r)
            )
            scope.drawCircle(b, radius = r, center = Offset(q.x, q.y))
        }
        for (sp in splats) {
            val alpha = if (sp.t < 3.0f) 1f else max(0f, 1f - (sp.t - 3.0f) / 1.4f)
            val slide = if (sp.t > 2.4f) (sp.t - 2.4f) * 5f * d else 0f
            if (alpha > 0.01f) draw3DVolumetricSnowSplat(scope, sp.x, sp.y + slide, sp.scale * d, alpha, sp.rot, isDark, snowPalette)
        }
        for (s in glassSmudges) {
            val a = when {
                s.t < 0.5f -> s.t / 0.5f
                s.t < 2.2f -> 1f
                else -> max(0f, 1f - (s.t - 2.2f) / 2.4f)
            }
            if (a > 0.01f) {
                val r = 10f * d
                val fog = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to Color.White.copy(alpha = 0.26f * a),
                        0.6f to Color(0xFFECF4FC).copy(alpha = 0.14f * a),
                        1f to Color.Transparent
                    ),
                    center = Offset(s.x, s.y),
                    radius = r
                )
                scope.drawCircle(fog, radius = r, center = Offset(s.x, s.y))
            }
        }
        for (bp in breathPuffs) {
            if (bp.t < 0f) continue
            val a = if (bp.t < 0.25f) bp.t / 0.25f else max(0f, 1f - (bp.t - 0.25f) / 1.15f)
            if (a <= 0.01f) continue
            val r = bp.rDp * d * 1.15f
            val fg = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.82f * a),
                    0.58f to Color(0xFFE2EFFC).copy(alpha = 0.52f * a),
                    1f to Color.Transparent
                ),
                center = Offset(bp.x - r * 0.2f, bp.y - r * 0.2f),
                radius = max(1f, r)
            )
            scope.drawCircle(fg, radius = r, center = Offset(bp.x, bp.y))
        }
        for (sh in iceShards3D) {
            val a = min(1f, sh.life * 1.4f)
            val s = sh.sizeDp * d
            scope.withTransform({
                translate(sh.x, sh.y)
                rotate(sh.rot * 57.2958f, Offset.Zero)
            }) {
                val pth = Path().apply {
                    moveTo(-s, -s * 0.4f); lineTo(s * 0.3f, -s); lineTo(s, s * 0.35f); lineTo(-s * 0.25f, s * 0.9f); close()
                }
                val ig = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.95f * a), Color(0xFFB6E2FF).copy(alpha = 0.82f * a), Color(0xFF7ABEF5).copy(alpha = 0.68f * a)),
                    start = Offset(-s, -s), end = Offset(s, s)
                )
                drawPath(pth, brush = ig)
            }
        }
        for (mn in musicNotes) {
            val a = smoothStep01(mn.t / 0.2f) * smoothStep01((mn.maxT - mn.t) / 0.4f)
            if (a <= 0.02f) continue
            if (mn.kind == 2) {
                drawSparkStar(scope, mn.x, mn.y, mn.sizeDp * d * (0.7f + 0.3f * sin(mn.t * 10f)), mn.color.copy(alpha = a * 0.92f))
            } else {
                drawTextProp(scope, if (mn.kind == 0) "♪" else "♫", mn.x, mn.y, mn.sizeDp * 1.45f * d, mn.color.copy(alpha = a * 0.92f), bold = true)
            }
        }
        for (sm in pcSmokes) {
            val a = smoothStep01(sm.t / 0.2f) * smoothStep01((1.35f - sm.t) / 0.55f)
            if (a <= 0.01f) continue
            val r = sm.rDp * d
            val c0 = if (sm.isSteam) Color.White.copy(alpha = 0.72f * a) else Color(0xFF94A3B8).copy(alpha = 0.48f * a)
            scope.drawCircle(Brush.radialGradient(listOf(c0, Color.Transparent), center = Offset(sm.x, sm.y), radius = max(1f, r)), radius = r, center = Offset(sm.x, sm.y))
        }
    }

    private fun drawGummyStar(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        radiusPx: Float,
        yawVal: Float,
        pitchVal: Float,
        rollVal: Float,
        puffVal: Float,
        sx: Float,
        sy: Float,
        isDark: Boolean,
        accentColor: Color,
        themeModeStar: Boolean,
        snowPalette: SnowPalette,
        agslShader: Any?,
        agslPaint: AndroidPaint?
    ) {
        // 脚底着地柔影（紧贴底角下方）
        val shadowY = cy + radiusPx * 0.91f * sy * zoom
        val shadowRx = radiusPx * 0.92f * (sx * 0.92f + iceBlock * 0.35f) * zoom
        val shadowRy = radiusPx * 0.20f * zoom
        scope.drawOval(
            brush = Brush.radialGradient(
                listOf(
                    if (isDark) Color.Black.copy(alpha = 0.38f) else snowPalette.haloLight.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                center = Offset(cx, shadowY),
                radius = max(1f, shadowRx)
            ),
            topLeft = Offset(cx - shadowRx, shadowY - shadowRy),
            size = Size(shadowRx * 2f, shadowRy * 2f)
        )

        val spriteSpan = radiusPx * 4.42f * zoom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader is RuntimeShader && agslPaint != null) {
            agslShader.setFloatUniform("uResolution", spriteSpan, spriteSpan)
            agslShader.setFloatUniform("uYaw", yawVal)
            agslShader.setFloatUniform("uPitch", pitchVal)
            agslShader.setFloatUniform("uRoll", -rollVal)
            agslShader.setFloatUniform("uPuff", puffVal.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uSquash", sx, sy)
            agslShader.setFloatUniform("uFrost", frost.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uHeadSnow", headSnow.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uBellySnow", bellySnow.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uFaceSnow", faceSnow.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uSnowCoat", snowCoat.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uIceBlock", iceBlock.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uIceCrack", iceCrack.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uGlassPress", glassPress.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uThemeMode", if (themeModeStar) 1f else 0f)
            agslShader.setFloatUniform("uThemeCol", accentColor.red, accentColor.green, accentColor.blue)
            agslShader.setFloatUniform("uSnowBright", snowPalette.bright.red, snowPalette.bright.green, snowPalette.bright.blue)
            agslShader.setFloatUniform("uSnowMid", snowPalette.mid.red, snowPalette.mid.green, snowPalette.mid.blue)
            agslShader.setFloatUniform("uSnowShadow", snowPalette.shadow.red, snowPalette.shadow.green, snowPalette.shadow.blue)
            agslShader.setFloatUniform("uHatOn", hatBlend.coerceIn(0f, 1f))
            agslShader.setFloatUniform("uHatSway", hatPomAngle, hatSwayY, hatSwayZ)
            agslShader.setFloatUniform("uSquash3D", (squash + stretchBias).coerceIn(-0.24f, 0.28f))
            agslShader.setFloatUniform("uBendFwd", bendFwd.coerceIn(-0.45f, 0.58f))
            agslPaint.shader = agslShader

            scope.drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.translate(cx - spriteSpan * 0.5f, cy - spriteSpan * 0.5f)
                nc.drawRect(0f, 0f, spriteSpan, spriteSpan, agslPaint)
                nc.restore()
            }
        } else {
            // API < 33 优雅 2D 圆润软糖四角星降级
            val r = radiusPx * 0.94f * zoom
            val c = r * (0.28f + puffVal * 0.34f)
            scope.withTransform({
                translate(cx, cy)
                rotate(rollVal * 57.2958f, Offset.Zero)
                scale(sx, sy, Offset.Zero)
            }) {
                val starPath = Path().apply {
                    moveTo(0f, -r)
                    quadraticBezierTo(c, -c, r, 0f)
                    quadraticBezierTo(c, c, 0f, r)
                    quadraticBezierTo(-c, c, -r, 0f)
                    quadraticBezierTo(-c, -c, 0f, -r)
                    close()
                }
                val colTop = if (snowCoat > 0.5f) snowPalette.bright else if (themeModeStar) accentColor else Color(0xFFFF426E)
                val colMid = if (snowCoat > 0.5f) snowPalette.mid else if (themeModeStar) accentColor.copy(alpha = 0.85f) else Color(0xFF1F8BFF)
                val colBot = if (snowCoat > 0.5f) snowPalette.shadow else if (themeModeStar) accentColor else Color(0xFF0AD987)
                drawPath(starPath, Brush.linearGradient(listOf(colTop, colMid, colBot), Offset(0f, -r), Offset(0f, r)))
                if (iceBlock > 0.1f) {
                    drawRoundRect(
                        color = Color(0xFFAEE2FF).copy(alpha = 0.52f * iceBlock),
                        topLeft = Offset(-r * 0.95f, -r * 0.95f),
                        size = Size(r * 1.9f, r * 1.9f),
                        cornerRadius = CornerRadius(r * 0.25f, r * 0.25f)
                    )
                }
            }
        }
    }

    // --- 统一无描边 3D 绒绒哑光磨砂雪球（Android 13+ AGSL 硬件像素级粉雪噪点，100% 零珠光！） ---
    private fun draw3DVolumetricSnowball(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        rPx: Float,
        hasBug: Boolean,
        rot: Float,
        alpha: Float,
        groundShadow: Boolean,
        isDark: Boolean,
        palette: SnowPalette,
        seed: Float = 0f
    ) {
        if (alpha <= 0.01f || rPx <= 0.5f) return
        if (groundShadow) {
            scope.drawOval(
                brush = Brush.radialGradient(
                    listOf(
                        (if (isDark) Color.Black.copy(alpha = 0.34f * alpha) else palette.haloLight.copy(alpha = 0.22f * alpha)),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy + rPx * 0.84f),
                    radius = max(1f, rPx * 1.06f)
                ),
                topLeft = Offset(cx - rPx * 1.06f, cy + rPx * 0.52f),
                size = Size(rPx * 2.12f, rPx * 0.64f)
            )
        }

        val sbShader = activeSnowballShader
        val sbPaint = activeSnowballPaint
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && sbShader is RuntimeShader && sbPaint != null && rPx >= 2.2f) {
            val span = rPx * 2.82f
            val haloCol = if (isDark) Color.Black else palette.haloLight
            sbShader.setFloatUniform("uResolution", span, span)
            sbShader.setFloatUniform("uRot", rot)
            sbShader.setFloatUniform("uSeed", seed)
            sbShader.setFloatUniform("uAlpha", alpha.coerceIn(0f, 1f))
            sbShader.setFloatUniform("uSnowBright", palette.bright.red, palette.bright.green, palette.bright.blue)
            sbShader.setFloatUniform("uSnowBody", palette.body.red, palette.body.green, palette.body.blue)
            sbShader.setFloatUniform("uSnowMid", palette.mid.red, palette.mid.green, palette.mid.blue)
            sbShader.setFloatUniform("uSnowShadow", palette.shadow.red, palette.shadow.green, palette.shadow.blue)
            sbShader.setFloatUniform("uHaloCol", haloCol.red, haloCol.green, haloCol.blue)
            sbShader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
            sbPaint.shader = sbShader
            scope.drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.translate(cx - span * 0.5f, cy - span * 0.5f)
                nc.drawRect(0f, 0f, span, span, sbPaint)
                nc.restore()
            }
        } else {
            // 低版本优雅降级：纯哑光手搓绒雪球（彻底删掉珍珠暗环回亮与光滑反光点！）
            scope.drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        (if (isDark) Color.Black.copy(alpha = 0.22f * alpha) else palette.haloLight.copy(alpha = 0.22f * alpha)),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy + rPx * 0.14f),
                    radius = max(1f, rPx * 1.22f)
                ),
                radius = rPx * 1.22f,
                center = Offset(cx, cy + rPx * 0.14f)
            )
            // 平缓线性哑光漫反射（无偏心珍珠亮点、无边缘暗带回亮）
            val matteBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to palette.body.copy(alpha = alpha),
                    0.55f to palette.mid.copy(alpha = alpha),
                    1.00f to palette.shadow.copy(alpha = alpha)
                ),
                start = Offset(cx - rPx * 0.7f, cy - rPx * 0.8f),
                end = Offset(cx + rPx * 0.7f, cy + rPx * 0.9f)
            )
            scope.drawCircle(brush = matteBrush, radius = rPx * 0.92f, center = Offset(cx, cy))
            if (rPx >= 3.0f) {
                for (k in 0 until 7) {
                    val ang = rot + seed + k * 0.8976f + sin(seed * 1.7f + k) * 0.18f
                    val dist = rPx * (0.50f + 0.08f * sin(seed * 2.3f + k * 1.9f))
                    val lobeR = rPx * (0.44f + 0.06f * cos(seed * 3.1f + k * 2.1f))
                    scope.drawCircle(brush = matteBrush, radius = lobeR, center = Offset(cx + cos(ang) * dist, cy + sin(ang) * dist))
                }
            }
            if (rPx >= 4.0f) {
                for (k in 0 until 8) {
                    val ang = rot + seed * 1.3f + k * 0.7854f
                    val rad = rPx * (0.28f + 0.44f * ((k * 37 % 10) / 10f))
                    val px = cx + cos(ang) * rad
                    val py = cy + sin(ang) * rad
                    val c = if (k % 2 == 0) palette.shadow.copy(alpha = 0.36f * alpha) else palette.bright.copy(alpha = 0.50f * alpha)
                    scope.drawCircle(color = c, radius = max(0.8f, rPx * 0.12f), center = Offset(px, py))
                }
            }
        }

        if (hasBug && rPx >= 14f) {
            drawCarvedSnowBugText(scope, cx, cy, rPx / 15f, alpha, palette)
        }
    }

    private fun drawCarvedSnowBugText(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        scale: Float,
        alpha: Float,
        palette: SnowPalette
    ) {
        scope.withTransform({
            translate(cx, cy)
            scale(scale, scale, Offset.Zero)
        }) {
            val glyphPath = Path().apply {
                // 'b'
                moveTo(-11.2f, -5.0f); lineTo(-11.0f, 3.8f)
                moveTo(-11.0f, 0.2f)
                cubicTo(-11.0f, -2.4f, -6.2f, -2.4f, -6.2f, 0.8f)
                cubicTo(-6.2f, 4.0f, -11.0f, 4.0f, -11.0f, 1.8f)
                // 'u'
                moveTo(-3.4f, -1.4f); lineTo(-3.4f, 1.9f)
                cubicTo(-3.4f, 3.9f, 0.8f, 3.9f, 0.8f, 1.6f)
                moveTo(0.8f, -1.4f); lineTo(0.9f, 3.6f)
                // 'g'
                moveTo(8.8f, -0.4f)
                cubicTo(8.8f, -2.5f, 4.2f, -2.5f, 4.2f, 0.5f)
                cubicTo(4.2f, 3.2f, 8.8f, 3.2f, 8.8f, 0.6f)
                moveTo(8.8f, -1.3f); lineTo(8.8f, 4.2f)
                cubicTo(8.8f, 6.8f, 4.8f, 6.9f, 4.4f, 5.2f)
            }
            withTransform({ translate(0.55f, 0.95f) }) {
                drawPath(glyphPath, palette.bright.copy(alpha = 0.95f * alpha), style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            withTransform({ translate(-0.45f, -0.65f) }) {
                drawPath(glyphPath, palette.carveDark.copy(alpha = 0.86f * alpha), style = Stroke(2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawPath(glyphPath, palette.carveMid.copy(alpha = 0.90f * alpha), style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    private fun draw3DVolumetricSnowSplat(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        scale: Float,
        alpha: Float,
        rotRad: Float,
        isDark: Boolean,
        palette: SnowPalette
    ) {
        val lobes = arrayOf(
            Triple(0f, -9.2f, 9.6f), Triple(9.4f, -4.2f, 8.6f), Triple(10.2f, 3.6f, 8.8f),
            Triple(0f, 8.4f, 9.8f), Triple(-10.2f, 3.4f, 8.8f), Triple(-9.4f, -4.4f, 8.6f)
        )
        scope.withTransform({
            translate(cx, cy)
            rotate(rotRad * 57.2958f, Offset.Zero)
            scale(scale, scale, Offset.Zero)
        }) {
            val shColor = if (isDark) Color.Black.copy(alpha = 0.30f * alpha) else palette.haloLight.copy(alpha = 0.24f * alpha)
            drawCircle(Brush.radialGradient(listOf(shColor, Color.Transparent), center = Offset(0f, 2.4f), radius = 25f), radius = 25f, center = Offset(0f, 2.4f))
            // 哑光粉雪饼（平缓线性漫反射，零珠光高光斑！）
            val matteDome = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to palette.body.copy(alpha = alpha),
                    0.58f to palette.mid.copy(alpha = alpha),
                    1f to palette.shadow.copy(alpha = alpha)
                ),
                start = Offset(-14f, -16f),
                end = Offset(14f, 18f)
            )
            drawCircle(matteDome, radius = 13.5f, center = Offset.Zero)
            for ((lx, ly, lr) in lobes) {
                drawCircle(matteDome, radius = lr, center = Offset(lx, ly))
            }
            // 绒绒磨砂粉雪颗粒点缀
            val specks = arrayOf(-11f to -6f, 8f to -9f, -6f to 10f, 12f to 4f, -13f to 3f, 3f to -11f)
            for (k in specks.indices) {
                val (sx, sy) = specks[k]
                drawCircle(
                    color = if (k % 2 == 0) palette.bright.copy(alpha = 0.55f * alpha) else palette.shadow.copy(alpha = 0.34f * alpha),
                    radius = if (k % 2 == 0) 1.6f else 2.1f,
                    center = Offset(sx, sy)
                )
            }
            drawCircle(palette.mid.copy(alpha = alpha), radius = 2.4f, center = Offset(-20.5f, -5.8f))
            drawCircle(palette.mid.copy(alpha = alpha), radius = 2.0f, center = Offset(20.0f, 5.2f))
        }
        drawCarvedSnowBugText(scope, cx, cy, scale * 0.96f, alpha, palette)
    }

    private fun draw3DSnowman(
        scope: DrawScope,
        rim: InputRimGeometry,
        snow: SeasonalSnowFieldState?,
        isDark: Boolean,
        accentColor: Color,
        palette: SnowPalette
    ) {
        val d = rim.density
        val b = snowman.build
        val base = rim.inputTop - (snow?.getDriftHeightPxAtX(snowman.x, rim) ?: 0f) * 0.5f
        val sx = snowman.x

        if (christmasMode) {
            // 圣诞限定：直接搓一只软萌 3D 蹲坐小鹿雪人！（毛绒小雪尾 + 前爪小雪蹄 + 焦糖小鹿角 + 粉雪鹿耳朵 + 圣诞红绒领结金铃铛 + 软糯小雪吻红鼻头！）
            val bodyR = 8.4f * smoothStep01(b / 0.55f) * d
            val headR = 6.2f * smoothStep01((b - 0.48f) / 0.40f) * d
            val bodyY = base - bodyR * 0.88f
            val tailDir = if (snowman.side >= 0) 1f else -1f

            // 1. 屁股旁边露出的迷你蓬松小雪尾巴
            if (bodyR > 2.5f * d) {
                draw3DVolumetricSnowball(scope, sx + tailDir * bodyR * 0.88f, bodyY + bodyR * 0.22f, 2.5f * d * smoothStep01(b / 0.55f), false, 0.3f, 1f, false, isDark, palette, 1.9f)
            }
            // 2. 胖乎乎 3D 粉雪小鹿身体
            draw3DVolumetricSnowball(scope, sx, bodyY, bodyR, false, 0.1f, 1f, true, isDark, palette, 0.8f)
            // 3. 稳稳踩在雪毯上的两只圆滚滚前爪小雪蹄
            if (bodyR > 3.2f * d) {
                val pawR = 2.65f * d * smoothStep01(b / 0.55f)
                draw3DVolumetricSnowball(scope, sx - 4.7f * d, base - pawR * 0.82f, pawR, false, -0.2f, 1f, false, isDark, palette, 3.3f)
                draw3DVolumetricSnowball(scope, sx + 4.7f * d, base - pawR * 0.82f, pawR, false, 0.2f, 1f, false, isDark, palette, 4.1f)
            }
            if (headR < 0.6f * d) return

            val headY = bodyY - (bodyR + headR) * 0.80f
            val faceA = smoothStep01((b - 0.90f) / 0.10f)
            val earA = smoothStep01((b - 0.78f) / 0.18f)

            // 4. 脖子阴影 + 圣诞草莓绒红项圈围巾 & 暖香槟金小铃铛
            scope.drawOval(
                brush = Brush.radialGradient(listOf(palette.haloLight.copy(alpha = 0.32f), Color.Transparent), center = Offset(sx, headY + headR * 0.95f), radius = max(1f, headR)),
                topLeft = Offset(sx - headR * 0.95f, headY + headR * 0.58f),
                size = Size(headR * 1.9f, headR * 0.76f)
            )
            if (faceA > 0.01f) {
                val collarBrush = Brush.verticalGradient(
                    listOf(Color(0xFFF05568).copy(alpha = faceA), Color(0xFFC23247).copy(alpha = faceA)),
                    startY = headY + headR * 0.60f, endY = headY + headR * 1.12f
                )
                scope.drawRoundRect(collarBrush, Offset(sx - headR * 0.88f, headY + headR * 0.62f), Size(headR * 1.76f, 2.9f * d), CornerRadius(1.45f * d, 1.45f * d))
                // 胸口小金铃铛
                val bellY = headY + headR * 0.96f
                scope.drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFFFF4C8).copy(alpha = faceA), Color(0xFFE7BC63).copy(alpha = faceA), Color(0xFFA87D2F).copy(alpha = faceA)),
                        center = Offset(sx - 0.5f * d, bellY - 0.5f * d),
                        radius = 2.4f * d
                    ),
                    radius = 1.95f * d,
                    center = Offset(sx, bellY)
                )
                scope.drawCircle(Color(0xFF7A561A).copy(alpha = faceA), 0.45f * d, Offset(sx, bellY + 0.55f * d))
            }

            // 5. 长在耳朵中间的 3D 焦糖胡桃木小鹿角（放在头后层自然从头顶长出！）
            if (earA > 0.02f) {
                draw3DCaramelAntlers(scope, sx, headY - headR * 0.64f, 0f, d, scale = 0.76f * earA, withBell = false, pomAngle = 0f)
                // 6. 两只毛茸茸小雪鹿耳朵（左右微微向外张开 + 暖浅粉耳廓内里）
                for (side in intArrayOf(-1, 1)) {
                    val s = side.toFloat()
                    scope.withTransform({
                        translate(sx + s * headR * 0.82f, headY - headR * 0.48f)
                        rotate(s * 34f, Offset.Zero)
                    }) {
                        val ew = 3.2f * d * earA
                        val eh = 4.6f * d * earA
                        drawOval(
                            brush = Brush.verticalGradient(listOf(palette.bright, palette.body, palette.mid), -eh * 0.5f, eh * 0.5f),
                            topLeft = Offset(-ew * 0.5f, -eh * 0.5f),
                            size = Size(ew, eh)
                        )
                        drawOval(
                            color = Color(0xFFF2C6CC).copy(alpha = 0.72f * earA),
                            topLeft = Offset(-ew * 0.28f, -eh * 0.28f),
                            size = Size(ew * 0.56f, eh * 0.58f)
                        )
                    }
                }
            }

            // 7. 软糯 3D 粉雪鹿头 + 微微鼓起的立体小雪吻
            draw3DVolumetricSnowball(scope, sx, headY, headR, false, -0.10f, 1f, false, isDark, palette, 2.4f)
            if (faceA > 0.01f) {
                // 立体小雪吻（柔和暖米白粉雪凸起，一眼就是软萌小鹿脸！）
                val muzY = headY + 1.45f * d
                scope.drawOval(
                    brush = Brush.radialGradient(
                        listOf(palette.bright.copy(alpha = 0.96f * faceA), palette.body.copy(alpha = 0.90f * faceA), palette.mid.copy(alpha = 0.65f * faceA)),
                        center = Offset(sx - 0.5f * d, muzY - 0.5f * d),
                        radius = 3.4f * d
                    ),
                    topLeft = Offset(sx - 3.1f * d, muzY - 2.0f * d),
                    size = Size(6.2f * d, 4.0f * d)
                )
                // 暖可可圆豆眼
                scope.drawCircle(Color(0xFF3E2D28).copy(alpha = faceA), 0.90f * d, Offset(sx - 2.15f * d, headY - 0.95f * d))
                scope.drawCircle(Color(0xFF3E2D28).copy(alpha = faceA), 0.90f * d, Offset(sx + 2.15f * d, headY - 0.95f * d))
                // 哑光鲁道夫草莓红圆鼻头（0 塑料反光，软绒质感！）
                scope.drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFF57485).copy(alpha = faceA), Color(0xFFDE4257).copy(alpha = faceA), Color(0xFFAD283B).copy(alpha = faceA)),
                        center = Offset(sx - 0.4f * d, muzY - 0.9f * d),
                        radius = 1.85f * d
                    ),
                    radius = 1.45f * d,
                    center = Offset(sx, muzY - 0.45f * d)
                )
            }
            return
        }

        val bodyR = 8.8f * smoothStep01(b / 0.55f) * d
        val headR = 6.3f * smoothStep01((b - 0.5f) / 0.4f) * d
        val bodyY = base - bodyR * 0.9f
        draw3DVolumetricSnowball(scope, sx, bodyY, bodyR, false, 0.1f, 1f, true, isDark, palette, 0.8f)
        if (headR < 0.6f * d) return
        val headY = bodyY - (bodyR + headR) * 0.85f

        // 脖子立体阴影（与雪色同步）
        scope.drawOval(
            brush = Brush.radialGradient(listOf(palette.haloLight.copy(alpha = 0.32f), Color.Transparent), center = Offset(sx, headY + headR * 0.95f), radius = max(1f, headR)),
            topLeft = Offset(sx - headR * 0.95f, headY + headR * 0.58f),
            size = Size(headR * 1.9f, headR * 0.76f)
        )
        // 3D 小围巾
        val scarfA = smoothStep01((b - 0.9f) / 0.1f)
        if (scarfA > 0.01f) {
            val sc = Brush.verticalGradient(
                listOf(accentColor.copy(alpha = scarfA), accentColor.copy(red = accentColor.red * 0.75f, green = accentColor.green * 0.75f, blue = accentColor.blue * 0.75f, alpha = scarfA)),
                startY = headY + headR * 0.6f, endY = headY + headR * 1.15f
            )
            scope.drawRoundRect(sc, Offset(sx - headR * 0.9f, headY + headR * 0.62f), Size(headR * 1.8f, 3.0f * d), CornerRadius(1.5f * d, 1.5f * d))
            scope.drawRoundRect(sc, Offset(sx + headR * 0.25f, headY + headR * 0.8f), Size(2.7f * d, 5.0f * d), CornerRadius(1.3f * d, 1.3f * d))
        }
        draw3DVolumetricSnowball(scope, sx - 0.2f * d, headY, headR, false, -0.15f, 1f, false, isDark, palette, 2.4f)
        val faceA = smoothStep01((b - 0.96f) / 0.04f)
        if (faceA > 0.01f) {
            scope.drawCircle(Color(0xFF3B302C).copy(alpha = faceA), 0.85f * d, Offset(sx - 2.0f * d, headY - 0.7f * d))
            scope.drawCircle(Color(0xFF3B302C).copy(alpha = faceA), 0.85f * d, Offset(sx + 1.6f * d, headY - 0.6f * d))
            scope.drawOval(
                Brush.verticalGradient(listOf(Color(0xFFFFA387).copy(alpha = faceA), Color(0xFFE06348).copy(alpha = faceA)), headY, headY + 1.7f * d),
                Offset(sx - 1.6f * d, headY - 0.15f * d), Size(2.8f * d, 1.76f * d)
            )
        }
    }

    /** 圣诞限定头饰：真正深套在顶角上的明亮纯哑光毛茸茸圣诞帽（0 塑料反光、绒布毛边 + 物理弹簧毛球！） */
    private fun draw3DVelvetSantaHat(
        scope: DrawScope,
        hx: Float,
        hy: Float,
        rollRad: Float,
        pomAngle: Float,
        d: Float,
        isDark: Boolean,
        accentColor: Color,
        themeModeStar: Boolean,
        palette: SnowPalette
    ) {
        // 明亮温柔的暖草莓绒红（绝不暗沉发黑；皮肤同色模式柔和提亮，零塑料感！）
        val plushHi = if (themeModeStar) {
            Color(
                red = (accentColor.red + 0.22f).coerceAtMost(1f),
                green = (accentColor.green + 0.15f).coerceAtMost(1f),
                blue = (accentColor.blue + 0.15f).coerceAtMost(1f),
                alpha = 1f
            )
        } else Color(0xFFF46072)
        val plushMid = if (themeModeStar) {
            Color(
                red = (accentColor.red + 0.08f).coerceAtMost(1f),
                green = (accentColor.green + 0.05f).coerceAtMost(1f),
                blue = (accentColor.blue + 0.05f).coerceAtMost(1f),
                alpha = 1f
            )
        } else Color(0xFFE24459)
        val plushDeep = if (themeModeStar) {
            Color(accentColor.red * 0.78f, accentColor.green * 0.78f, accentColor.blue * 0.78f, 1f)
        } else Color(0xFFC23247)

        scope.withTransform({
            translate(hx, hy)
            rotate((rollRad + 0.06f) * 57.2958f, Offset.Zero)
        }) {
            // 1. 帽檐贴合顶角下方的柔和接触阴影（让帽子真正“抱套”在顶角上而不是贴上去的！）
            drawOval(
                brush = Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(0f, 3.6f * d),
                    radius = 9.8f * d
                ),
                topLeft = Offset(-9.8f * d, 1.0f * d),
                size = Size(19.6f * d, 5.4f * d)
            )

            // 弹簧驱动帽尖自然垂弯与大毛球摆动
            val tipX = (7.8f + sin(pomAngle) * 7.5f) * d
            val tipY = (-9.5f + abs(sin(pomAngle)) * 4.8f) * d
            val ctrlX = (2.6f + sin(pomAngle) * 3.6f) * d
            val ctrlY = -14.2f * d

            // 2. 纯哑光毛绒帽身（更宽厚圆润，彻底盖住四角星顶角尖端，无任何塑料高光条！）
            val cone = Path().apply {
                moveTo(-9.2f * d, 2.2f * d)
                cubicTo(-7.2f * d, -5.8f * d, -3.5f * d, -13.2f * d, ctrlX, ctrlY)
                quadraticTo(tipX + 1.8f * d, ctrlY + 2.5f * d, tipX, tipY)
                cubicTo(7.4f * d, -5.8f * d, 8.6f * d, -1.2f * d, 9.2f * d, 2.2f * d)
                quadraticTo(0f, 4.0f * d, -9.2f * d, 2.2f * d)
                close()
            }
            val plushBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to plushHi,
                    0.55f to plushMid,
                    1f to plushDeep
                ),
                start = Offset(-8f * d, -12f * d),
                end = Offset(9f * d, 3f * d)
            )
            drawPath(path = cone, brush = plushBrush)

            // 红绒布表面的细密哑光毛绒织物颗粒（模拟毛毡/羊羔绒，彻底告别光滑塑料感！）
            val fabricFuzz = arrayOf(
                Triple(-6.4f, -1.8f, 1.6f), Triple(-4.2f, -6.2f, 1.5f), Triple(-1.4f, -9.8f, 1.5f),
                Triple(2.0f, -11.4f, 1.5f), Triple(5.2f, -9.2f, 1.4f), Triple(6.6f, -3.4f, 1.5f),
                Triple(-2.6f, -3.4f, 1.4f), Triple(1.6f, -5.2f, 1.4f), Triple(4.0f, -1.4f, 1.4f),
                Triple(-0.6f, -1.6f, 1.3f), Triple(3.2f, -7.8f, 1.3f), Triple(-5.2f, -4.0f, 1.3f)
            )
            for (i in fabricFuzz.indices) {
                val (fx, fy, fr) = fabricFuzz[i]
                val fc = if (i % 2 == 0) plushHi.copy(alpha = 0.68f) else plushDeep.copy(alpha = 0.42f)
                drawCircle(color = fc, radius = fr * d, center = Offset(fx * d, fy * d))
            }

            // 3. 向下微微弯弧包覆顶角的超厚毛茸茸羊羔绒帽檐（9 颗高低错落绒球 + 边缘细毛绒粒，0 光泽！）
            val brimMatte = Brush.linearGradient(
                listOf(palette.bright, palette.body, palette.mid),
                start = Offset(0f, -1.2f * d),
                end = Offset(0f, 5.4f * d)
            )
            val brimPts = arrayOf(
                Triple(-8.6f, 2.2f, 2.35f), Triple(-6.5f, 1.7f, 2.75f), Triple(-4.2f, 1.3f, 2.95f),
                Triple(-1.8f, 1.1f, 3.05f), Triple(0.4f, 1.0f, 3.10f), Triple(2.6f, 1.2f, 2.95f),
                Triple(4.8f, 1.5f, 2.80f), Triple(6.9f, 1.9f, 2.65f), Triple(8.6f, 2.3f, 2.30f)
            )
            for ((bx, by, br) in brimPts) {
                drawCircle(brush = brimMatte, radius = br * d, center = Offset(bx * d, by * d))
            }
            // 帽檐外圈细碎绒毛凸点（让轮廓一看就毛茸茸软绵绵！）
            for (k in -8..8) {
                val fx = k * 1.08f * d
                val arcY = (1.1f + (k * k) * 0.018f) * d
                val jitter = if (k % 2 == 0) -2.1f * d else 2.2f * d
                drawCircle(
                    color = if (k % 2 == 0) palette.bright.copy(alpha = 0.85f) else palette.shadow.copy(alpha = 0.35f),
                    radius = 1.15f * d,
                    center = Offset(fx, arcY + jitter)
                )
            }

            // 4. 帽尖物理弹簧大毛球（复用 AGSL 绒绒磨砂毛球渲染，100% 毛茸茸零反光！）
            draw3DVolumetricSnowball(
                scope = this,
                cx = tipX,
                cy = tipY,
                rPx = 3.55f * d,
                hasBug = false,
                rot = pomAngle * 0.8f,
                alpha = 1f,
                groundShadow = false,
                isDark = isDark,
                palette = palette,
                seed = 3.7f
            )
        }
    }

    /** 圣诞限定头饰 2：3D 焦糖胡桃木色 Q 弹迷你小鹿角 + 暖香槟金小铃铛 */
    private fun draw3DCaramelAntlers(
        scope: DrawScope,
        hx: Float,
        hy: Float,
        rollRad: Float,
        d: Float,
        scale: Float,
        withBell: Boolean,
        pomAngle: Float
    ) {
        if (scale <= 0.05f) return
        val woodHi = Color(0xFFD69F6E)
        val woodMid = Color(0xFFA96F43)
        val woodDeep = Color(0xFF7B4A27)
        scope.withTransform({
            translate(hx, hy)
            rotate((rollRad + sin(pomAngle) * 0.05f) * 57.2958f, Offset.Zero)
            scale(scale, scale, Offset.Zero)
        }) {
            val brush = Brush.linearGradient(listOf(woodHi, woodMid, woodDeep), Offset(-9f * d, -12f * d), Offset(9f * d, 2f * d))
            for (side in intArrayOf(-1, 1)) {
                val s = side.toFloat()
                val antler = Path().apply {
                    moveTo(s * 3.8f * d, 1.5f * d)
                    cubicTo(s * 5.6f * d, -3.5f * d, s * 8.2f * d, -7.8f * d, s * 10.6f * d, -10.8f * d)
                    // 分叉 1（向内上）
                    moveTo(s * 6.8f * d, -4.6f * d)
                    quadraticTo(s * 5.2f * d, -8.2f * d, s * 6.4f * d, -11.2f * d)
                    // 分叉 2（向外）
                    moveTo(s * 8.4f * d, -7.2f * d)
                    quadraticTo(s * 11.4f * d, -7.4f * d, s * 12.6f * d, -9.0f * d)
                }
                drawPath(antler, brush = brush, style = Stroke(width = 2.15f * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (withBell) {
                val bellY = 1.6f * d
                val bellR = 2.4f * d
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFFFF4C8), Color(0xFFE7BC63), Color(0xFFA87D2F)),
                        center = Offset(-0.7f * d, bellY - 0.7f * d),
                        radius = bellR * 1.2f
                    ),
                    radius = bellR,
                    center = Offset(0f, bellY)
                )
                drawCircle(color = Color(0xFF7A561A), radius = 0.55f * d, center = Offset(0f, bellY + 0.8f * d))
            }
        }
    }

    /** 圣诞剧场 1：高大精致 4 层毛绒雾松 3D 圣诞树（树高 ~54dp，缠绕香槟金彩带 + 哑光彩球 + 蓬松粉雪 + 淡鹅黄流光星灯！） */
    /**
     * v4.4 立体蓬松松枝红果圣诞花环（多层次毛绒松叶云 + 红冬青浆果 + 哑光红金球 + 暖黄小灯 + 精致缩小版红丝绒蝴蝶结）
     * 支持分后景/前景两层渲染，实现小四角星从花环圆洞中间真·立体钻出！
     */
    private fun drawPlushChristmasWreath(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        radius: Float,
        scale: Float,
        tiltRad: Float,
        isFront: Boolean,
        isDark: Boolean
    ) {
        if (scale <= 0.02f) return
        val r = radius
        fun DrawScope.drawFoliageArc(aStart: Float, aEnd: Float, steps: Int, frontTone: Boolean) {
            val cols = if (frontTone) {
                arrayOf(Color(0xFF1D4A2E), Color(0xFF2D6B41), Color(0xFF488D58))
            } else {
                arrayOf(Color(0xFF143622), Color(0xFF215233), Color(0xFF367547))
            }
            for (i in 0..steps) {
                val frac = i.toFloat() / steps.toFloat()
                val a = aStart + (aEnd - aStart) * frac
                val seed = sin(i * 12.9898f + if (frontTone) 7.3f else 1.1f) * 43758.5453f
                val rj = ((seed - floor(seed)) - 0.5f) * r * 0.14f
                val px = cos(a) * (r + rj)
                val py = sin(a) * (r + rj)
                val tanDeg = (a + PI.toFloat() * 0.5f) * 57.2958f
                for (layer in 0..2) {
                    val off = (layer - 1) * r * 0.04f
                    val lx = px + cos(a) * off
                    val ly = py + sin(a) * off
                    val rx = r * (0.20f - layer * 0.03f)
                    val ry = r * (0.115f - layer * 0.018f)
                    val rotDeg = tanDeg + ((layer - 1) * 0.42f + (rj / max(1f, r)) * 1.4f) * 57.2958f
                    withTransform({
                        translate(lx, ly)
                        rotate(rotDeg, Offset.Zero)
                    }) {
                        drawOval(
                            color = cols[layer],
                            topLeft = Offset(-rx, -ry),
                            size = Size(rx * 2f, ry * 2f)
                        )
                    }
                }
            }
        }

        scope.withTransform({
            translate(cx, cy)
            scale(scale, scale, Offset.Zero)
            rotate(tiltRad * 57.2958f, Offset.Zero)
        }) {
            if (!isFront) {
                drawOval(
                    brush = Brush.radialGradient(
                        listOf(
                            if (isDark) Color.Black.copy(alpha = 0.34f) else Color(0xFF385676).copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(0f, r * 1.24f),
                        radius = max(1f, r * 1.05f)
                    ),
                    topLeft = Offset(-r * 0.96f, r * 1.06f),
                    size = Size(r * 1.92f, r * 0.36f)
                )
                drawFoliageArc(0f, PI.toFloat() * 2f, 34, frontTone = false)
                drawFoliageArc(PI.toFloat() * 1.05f, PI.toFloat() * 1.95f, 16, frontTone = true)
            } else {
                // 前景下沿松枝（立体遮挡正在钻洞的星体下半身）
                drawFoliageArc(-0.15f, PI.toFloat() + 0.15f, 20, frontTone = true)

                // 鲜红冬青浆果簇
                val berryAngles = floatArrayOf(0.25f, 0.95f, 2.20f, 2.90f, 3.62f, 5.78f)
                val berryOffs = arrayOf(-0.08f to -0.05f, 0.08f to -0.03f, 0.005f to 0.07f)
                for (a in berryAngles) {
                    val bx = cos(a) * r * 0.98f
                    val by = sin(a) * r * 0.98f
                    for ((oxF, oyF) in berryOffs) {
                        val bpx = bx + oxF * r
                        val bpy = by + oyF * r
                        val br = r * 0.082f
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color(0xFFFF767D), Color(0xFFD42233), Color(0xFF85101D)),
                                center = Offset(bpx - br * 0.3f, bpy - br * 0.3f),
                                radius = max(1f, br * 1.1f)
                            ),
                            radius = br,
                            center = Offset(bpx, bpy)
                        )
                    }
                }

                // 复古红 & 香槟金哑光圣诞小球
                val orbData = arrayOf(
                    Triple(0.56f, 0.13f, arrayOf(Color(0xFFFF828A), Color(0xFFC81E2E), Color(0xFF7A0D18))),
                    Triple(2.58f, 0.135f, arrayOf(Color(0xFFFF828A), Color(0xFFC81E2E), Color(0xFF7A0D18))),
                    Triple(1.96f, 0.105f, arrayOf(Color(0xFFFFF2BE), Color(0xFFE2B04B), Color(0xFF9A6C1D))),
                    Triple(3.32f, 0.105f, arrayOf(Color(0xFFFFF2BE), Color(0xFFE2B04B), Color(0xFF9A6C1D)))
                )
                for ((a, rf, cols) in orbData) {
                    val ox = cos(a) * r * 1.02f
                    val oy = sin(a) * r * 1.02f
                    val rr = r * rf
                    drawCircle(
                        brush = Brush.radialGradient(
                            cols.toList(),
                            center = Offset(ox - rr * 0.32f, oy - rr * 0.32f),
                            radius = max(1f, rr)
                        ),
                        radius = rr,
                        center = Offset(ox, oy)
                    )
                }

                // 呼吸闪烁暖黄小灯串
                val lightAngles = floatArrayOf(0.06f, 0.74f, 1.38f, 1.76f, 2.38f, 3.08f, 3.88f, 5.54f)
                for (li in lightAngles.indices) {
                    val a = lightAngles[li]
                    val lx = cos(a) * r * 0.94f
                    val ly = sin(a) * r * 0.94f
                    val tw = 0.72f + 0.28f * sin(stateTime * 4.8f + li * 1.6f)
                    val glowR = max(1f, r * 0.22f * tw)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                Color(0xFFFFF5B9).copy(alpha = 0.95f * tw),
                                Color(0xFFFFD666).copy(alpha = 0.36f * tw),
                                Color.Transparent
                            ),
                            center = Offset(lx, ly),
                            radius = glowR
                        ),
                        radius = glowR,
                        center = Offset(lx, ly)
                    )
                    drawCircle(color = Color(0xFFFFFDF2), radius = r * 0.046f, center = Offset(lx, ly))
                }

                // 顶部精致缩小版丝绒红蝴蝶结（绝不挡住花环圆洞！）
                val s = r * 0.54f
                withTransform({ translate(0f, -r * 0.95f) }) {
                    for (dir in intArrayOf(-1, 1)) {
                        val tailPath = Path().apply {
                            moveTo(dir * s * 0.05f, s * 0.05f)
                            quadraticTo(dir * s * 0.30f, s * 0.32f, dir * s * 0.42f, s * 0.64f)
                            lineTo(dir * s * 0.26f, s * 0.55f)
                            lineTo(dir * s * 0.16f, s * 0.70f)
                            quadraticTo(dir * s * 0.09f, s * 0.36f, dir * s * 0.01f, s * 0.08f)
                            close()
                        }
                        drawPath(
                            tailPath,
                            brush = Brush.linearGradient(
                                listOf(Color(0xFFB51526), Color(0xFFE32636), Color(0xFF9E1220)),
                                start = Offset.Zero,
                                end = Offset(dir * s * 0.44f, s * 0.68f)
                            )
                        )
                    }
                    for (dir in intArrayOf(-1, 1)) {
                        val earPath = Path().apply {
                            moveTo(0f, 0f)
                            cubicTo(dir * s * 0.24f, -s * 0.42f, dir * s * 0.78f, -s * 0.34f, dir * s * 0.72f, 0.02f * s)
                            cubicTo(dir * s * 0.68f, s * 0.32f, dir * s * 0.22f, s * 0.24f, 0f, s * 0.05f)
                            close()
                        }
                        drawPath(
                            earPath,
                            brush = Brush.radialGradient(
                                listOf(Color(0xFFF53B47), Color(0xFFCE1B2C), Color(0xFF840E1A)),
                                center = Offset(dir * s * 0.30f, -s * 0.10f),
                                radius = max(1f, s * 0.58f)
                            )
                        )
                    }
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFFFA4652), Color(0xFFC81A2A), Color(0xFF840D19)),
                            center = Offset(-s * 0.04f, -s * 0.05f),
                            radius = max(1f, s * 0.22f)
                        ),
                        topLeft = Offset(-s * 0.14f, -s * 0.14f),
                        size = Size(s * 0.28f, s * 0.28f),
                        cornerRadius = CornerRadius(s * 0.08f, s * 0.08f)
                    )
                }
            }
        }
    }

    private fun draw3DFrostedXmasTree(
        scope: DrawScope,
        cx: Float,
        baseY: Float,
        d: Float,
        build: Float,
        lit: Float,
        tiltRad: Float,
        isDark: Boolean,
        palette: SnowPalette
    ) {
        if (build <= 0.02f) return
        // 底部柔和落地影：永远平贴在雪面（在旋转之前绘制！），倒下时沿树冠倒向自然拉长铺平，绝不跟着树根一起翘起来当飞盘！
        val sinT = sin(tiltRad)
        val absSinT = abs(sinT)
        val groundY = baseY + absSinT * 12.5f * d
        val shCx = cx + sinT * 24f * d
        val shRx = (22f + absSinT * 18f) * d * smoothStep01(build / 0.35f)
        val shRy = 4.4f * d
        if (shRx > 1f) {
            scope.drawOval(
                brush = Brush.radialGradient(
                    listOf(if (isDark) Color.Black.copy(alpha = 0.40f) else palette.haloLight.copy(alpha = 0.26f), Color.Transparent),
                    center = Offset(shCx, groundY - 0.5f * d),
                    radius = max(1f, shRx)
                ),
                topLeft = Offset(shCx - shRx, groundY - 0.5f * d - shRy),
                size = Size(shRx * 2f, shRy * 2f)
            )
        }
        scope.withTransform({
            translate(cx, baseY)
            rotate(tiltRad * 57.2958f, Offset.Zero)
        }) {
            // 稳重胡桃木树干
            val trunkS = smoothStep01(build / 0.24f)
            if (trunkS > 0.02f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(Color(0xFFA67954), Color(0xFF704B32)), -4f * d, 4f * d),
                    topLeft = Offset(-3.6f * d, -8.8f * d * trunkS),
                    size = Size(7.2f * d, 8.8f * d * trunkS),
                    cornerRadius = CornerRadius(1.8f * d, 1.8f * d)
                )
            }
            // 4 层高大丰满低饱和毛绒雾松冠（总高 ~53.5dp，四角星坐树尖比例超绝像真正的树顶星！）
            val tiers = arrayOf(
                Triple(0.04f, -7.0f, 21.5f to 16.5f),
                Triple(0.24f, -18.2f, 18.2f to 15.2f),
                Triple(0.45f, -29.0f, 14.6f to 14.0f),
                Triple(0.66f, -39.2f, 10.6f to 14.2f)
            )
            val pineHi = if (isDark) Color(0xFF72A38B) else Color(0xFF63947C)
            val pineMid = if (isDark) Color(0xFF4B7862) else Color(0xFF426E58)
            val pineDeep = Color(0xFF2B4D3E)
            val garlandCol = Color(0xFFF6DF96)
            val ornamentCols = arrayOf(Color(0xFFF48BA1), Color(0xFFFFE59E), Color(0xFFF7C9D4), Color(0xFFF5D487))

            for (idx in tiers.indices) {
                val (startB, yBotDp, wh) = tiers[idx]
                val s = smoothStep01((build - startB) / 0.30f)
                if (s <= 0.02f) continue
                val w = wh.first * s * d
                val h = wh.second * s * d
                val yb = yBotDp * d
                val yt = yb - h

                // 扇形波浪毛绒松枝廓形（告别生硬几何三角形！）
                val tierPath = Path().apply {
                    moveTo(0f, yt)
                    cubicTo(w * 0.36f, yt + h * 0.24f, w * 0.86f, yb - h * 0.22f, w, yb)
                    quadraticTo(w * 0.66f, yb + 3.6f * d * s, w * 0.34f, yb + 1.4f * d * s)
                    quadraticTo(0f, yb + 4.4f * d * s, -w * 0.34f, yb + 1.4f * d * s)
                    quadraticTo(-w * 0.66f, yb + 3.6f * d * s, -w, yb)
                    cubicTo(-w * 0.86f, yb - h * 0.22f, -w * 0.36f, yt + h * 0.24f, 0f, yt)
                    close()
                }
                drawPath(
                    tierPath,
                    brush = Brush.linearGradient(
                        listOf(pineHi, pineMid, pineDeep),
                        start = Offset(-w * 0.6f, yt),
                        end = Offset(w * 0.7f, yb)
                    )
                )

                // 每层松枝底缘点缀蓬松毛绒软雪簇（纯哑光，同步 SnowPalette！）
                val snowR = 2.4f * d * s
                val snowMatte = Brush.linearGradient(listOf(palette.bright, palette.body, palette.mid), Offset(0f, yb - snowR), Offset(0f, yb + snowR * 1.4f))
                for (k in -3..3) {
                    val frac = k / 3.2f
                    val sx = frac * w * 0.90f
                    val sy = yb + (1f - abs(frac)) * 1.8f * d * s - 0.2f * d
                    drawCircle(brush = snowMatte, radius = snowR * (1.02f - abs(frac) * 0.24f), center = Offset(sx, sy))
                }

                // 缠绕树身的纤细香槟金波浪彩带（garland）
                if (idx < 3) {
                    val gPath = Path().apply {
                        moveTo(-w * 0.68f, yt + h * 0.52f)
                        quadraticTo(0f, yt + h * 0.86f, w * 0.68f, yt + h * 0.44f)
                    }
                    drawPath(
                        gPath,
                        color = garlandCol.copy(alpha = (0.45f + 0.45f * lit) * s),
                        style = Stroke(width = 1.05f * d, cap = StrokeCap.Round)
                    )
                }

                // 哑光迷你圣诞装饰彩球（柔和草莓粉 + 奶油金，绝不反光塑料感！）
                val ornSpots = arrayOf(-0.44f to 0.68f, 0.38f to 0.58f)
                for (oi in ornSpots.indices) {
                    val (oxF, oyF) = ornSpots[oi]
                    val ox = oxF * w
                    val oy = yt + oyF * h
                    val ornCol = ornamentCols[(idx * 2 + oi) % ornamentCols.size]
                    drawCircle(color = ornCol.copy(alpha = 0.92f * s), radius = 1.85f * d * s, center = Offset(ox, oy))
                }

                // 树尖坐星后从上到下“叮叮叮”流光点亮的淡鹅黄暖星灯！
                val tierLit = smoothStep01((lit - (3 - idx) * 0.14f) / 0.40f)
                if (tierLit > 0.02f) {
                    val bulbs = arrayOf(-0.56f to 0.74f, -0.08f to 0.52f, 0.52f to 0.72f)
                    for (bi in bulbs.indices) {
                        val (bxF, byF) = bulbs[bi]
                        val bx = bxF * w
                        val by = yt + byF * h
                        val twinkle = 0.75f + 0.25f * sin(stateTime * 5.2f + idx * 1.7f + bi * 2.1f)
                        val glowR = 5.6f * d * tierLit * twinkle
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color(0xFFFFF0A8).copy(alpha = 0.78f * tierLit * twinkle), Color.Transparent),
                                center = Offset(bx, by),
                                radius = max(1f, glowR)
                            ),
                            radius = glowR,
                            center = Offset(bx, by)
                        )
                        drawCircle(Color(0xFFFFFCE2).copy(alpha = 0.96f * tierLit), 1.45f * d, Offset(bx, by))
                    }
                }
            }

            // 树顶坐稳点亮时的柔和十字星芒（给坐在树尖上的小四角星加冕！）
            if (lit > 0.2f) {
                val topY = -53.4f * d
                val rayAlpha = (lit - 0.2f) * 0.65f * (0.78f + 0.22f * sin(stateTime * 4.5f))
                drawSparkStar(this, 0f, topY, 13.5f * d * lit, Color(0xFFFFF3B5).copy(alpha = rayAlpha))
            }
        }
    }

    /** 圣诞剧场 2：高级奶油金丝带 3D 磨砂礼盒（独立盒身 + 可颤动、弹飞旋转的立体盒盖！） */
    private fun draw3DXmasGiftBox(
        scope: DrawScope,
        cx: Float,
        baseY: Float,
        d: Float,
        alpha: Float,
        opened: Boolean,
        lidX: Float,
        lidY: Float,
        lidRot: Float,
        isDark: Boolean,
        accentColor: Color,
        palette: SnowPalette
    ) {
        val boxW = 17.5f * d
        val boxH = 13.5f * d
        val creamHi = Color(0xFFFFFAF2).copy(alpha = alpha)
        val creamMid = Color(0xFFF3E6D4).copy(alpha = alpha)
        val creamDeep = Color(0xFFDCC7AE).copy(alpha = alpha)
        val ribbonCol = Color(
            red = (accentColor.red * 0.65f + 0.35f * 0.78f),
            green = (accentColor.green * 0.65f + 0.35f * 0.24f),
            blue = (accentColor.blue * 0.65f + 0.35f * 0.32f),
            alpha = alpha
        )
        val goldCol = Color(0xFFDDB667).copy(alpha = alpha)

        // 落地柔影
        scope.drawOval(
            brush = Brush.radialGradient(
                listOf(if (isDark) Color.Black.copy(alpha = 0.38f * alpha) else palette.haloLight.copy(alpha = 0.26f * alpha), Color.Transparent),
                center = Offset(cx, baseY - 0.5f * d),
                radius = boxW * 0.75f
            ),
            topLeft = Offset(cx - boxW * 0.75f, baseY - 3.6f * d),
            size = Size(boxW * 1.5f, 6.2f * d)
        )
        // 盒身
        scope.drawRoundRect(
            brush = Brush.linearGradient(listOf(creamHi, creamMid, creamDeep), Offset(cx - boxW * 0.5f, baseY - boxH), Offset(cx + boxW * 0.5f, baseY)),
            topLeft = Offset(cx - boxW * 0.5f, baseY - boxH),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(2.6f * d, 2.6f * d)
        )
        // 盒身竖向丝带（香槟金滚边）
        scope.drawRect(color = ribbonCol, topLeft = Offset(cx - 2.1f * d, baseY - boxH), size = Size(4.2f * d, boxH))
        scope.drawLine(goldCol, Offset(cx - 2.1f * d, baseY - boxH), Offset(cx - 2.1f * d, baseY), strokeWidth = 0.55f * d)
        scope.drawLine(goldCol, Offset(cx + 2.1f * d, baseY - boxH), Offset(cx + 2.1f * d, baseY), strokeWidth = 0.55f * d)

        // 独立立体盒盖 + 蝴蝶结（未打开时盖在盒顶，打开后弹飞翻滚！）
        val drawLidAtX = if (opened) lidX else cx
        val drawLidAtY = if (opened) lidY else (baseY - boxH - 1.2f * d)
        val drawLidRot = if (opened) lidRot else 0f
        scope.withTransform({
            translate(drawLidAtX, drawLidAtY)
            rotate(drawLidRot * 57.2958f, Offset.Zero)
        }) {
            val lidW = boxW + 2.6f * d
            val lidH = 4.4f * d
            drawRoundRect(
                brush = Brush.linearGradient(listOf(creamHi, creamMid, creamDeep), Offset(-lidW * 0.5f, -lidH * 0.5f), Offset(lidW * 0.5f, lidH * 0.5f)),
                topLeft = Offset(-lidW * 0.5f, -lidH * 0.5f),
                size = Size(lidW, lidH),
                cornerRadius = CornerRadius(1.8f * d, 1.8f * d)
            )
            drawRect(color = ribbonCol, topLeft = Offset(-2.1f * d, -lidH * 0.5f), size = Size(4.2f * d, lidH))
            // 3D 蝴蝶结双环
            val leftBow = Path().apply {
                moveTo(0f, -lidH * 0.5f)
                cubicTo(-5.2f * d, -lidH * 0.5f - 4.4f * d, -6.2f * d, -lidH * 0.5f + 0.6f * d, 0f, -lidH * 0.5f + 0.4f * d)
                close()
            }
            val rightBow = Path().apply {
                moveTo(0f, -lidH * 0.5f)
                cubicTo(5.2f * d, -lidH * 0.5f - 4.4f * d, 6.2f * d, -lidH * 0.5f + 0.6f * d, 0f, -lidH * 0.5f + 0.4f * d)
                close()
            }
            drawPath(leftBow, color = ribbonCol)
            drawPath(rightBow, color = ribbonCol)
            drawCircle(color = goldCol, radius = 1.45f * d, center = Offset(0f, -lidH * 0.5f - 0.3f * d))
        }
    }

    /** 圣诞剧场 3：复古胡桃木 3D 迷你雪橇 + 暗金弯滑橇 + 车斗雪球 */
    private fun draw3DMiniWoodSled(
        scope: DrawScope,
        cx: Float,
        baseY: Float,
        dir: Int,
        d: Float,
        alpha: Float,
        hasCargo: Boolean,
        isDark: Boolean,
        palette: SnowPalette
    ) {
        scope.withTransform({
            translate(cx, baseY)
            scale(if (dir < 0) -1f else 1f, 1f, Offset.Zero)
        }) {
            // 底部暗金弯曲滑橇（前端翘起）
            val runner = Path().apply {
                moveTo(-18f * d, -1.2f * d)
                lineTo(13.5f * d, -1.2f * d)
                cubicTo(18.5f * d, -1.2f * d, 21.5f * d, -5.2f * d, 19.5f * d, -8.5f * d)
            }
            drawPath(runner, color = Color(0xFFD2A862).copy(alpha = alpha), style = Stroke(width = 2.0f * d, cap = StrokeCap.Round))
            // 前后支撑柱
            drawLine(Color(0xFF9C7644).copy(alpha = alpha), Offset(-11f * d, -1.5f * d), Offset(-11f * d, -5.8f * d), strokeWidth = 1.7f * d)
            drawLine(Color(0xFF9C7644).copy(alpha = alpha), Offset(9f * d, -1.5f * d), Offset(9f * d, -5.8f * d), strokeWidth = 1.7f * d)
            // 胡桃木雪橇木板车座
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFB57C52).copy(alpha = alpha), Color(0xFF7D4E30).copy(alpha = alpha)),
                    startY = -8.4f * d,
                    endY = -4.8f * d
                ),
                topLeft = Offset(-16.5f * d, -8.0f * d),
                size = Size(31f * d, 3.4f * d),
                cornerRadius = CornerRadius(1.5f * d, 1.5f * d)
            )
            // 车尾小靠背栏
            drawRoundRect(
                color = Color(0xFF98623D).copy(alpha = alpha),
                topLeft = Offset(-16.5f * d, -13.0f * d),
                size = Size(2.8f * d, 6.2f * d),
                cornerRadius = CornerRadius(1.2f * d, 1.2f * d)
            )
            // 车斗里载着的 3 颗磨砂小雪球（急刹前稳稳叠在后方）
            if (hasCargo) {
                draw3DVolumetricSnowball(this, -10.5f * d, -10.8f * d, 3.6f * d, false, stateTime * 1.2f, alpha, false, isDark, palette, 0.5f)
                draw3DVolumetricSnowball(this, -5.8f * d, -10.6f * d, 3.2f * d, false, -stateTime * 1.5f, alpha, false, isDark, palette, 1.7f)
                draw3DVolumetricSnowball(this, -8.4f * d, -14.2f * d, 2.8f * d, false, stateTime * 0.9f, alpha, false, isDark, palette, 2.9f)
            }
        }
    }

    private fun draw3DMiniComputer(scope: DrawScope, cx: Float, cy: Float, side: Int, scale: Float, d: Float, fireAmt: Float, successAmt: Float, isDark: Boolean) {
        scope.withTransform({
            translate(cx, cy)
            scale(scale * d * (if (side < 0) -1f else 1f), scale * d, Offset.Zero)
        }) {
            drawOval(
                Brush.radialGradient(listOf(if (isDark) Color.Black.copy(alpha = 0.42f) else Color(0xFF415673).copy(alpha = 0.22f), Color.Transparent), Offset(0f, -1f), 16f),
                Offset(-15f, -4.6f), Size(30f, 7.2f)
            )
            if (fireAmt > 0.02f) {
                withTransform({ translate(1f, -18f); scale(fireAmt, fireAmt, Offset.Zero) }) {
                    val fl = sin(stateTime * 22f) * 1.4f
                    val fl2 = cos(stateTime * 17f) * 1.2f
                    val tongues = arrayOf(
                        Triple(-4.5f, 15f + fl2, 5.5f to (Color(0xFFFF5E3A) to Color(0xFFFFB830))),
                        Triple(4.2f, 13f - fl2, 5.0f to (Color(0xFFFF4B2B) to Color(0xFFFFA726))),
                        Triple(0f, 19f + fl, 7.2f to (Color(0xFFFF6B2B) to Color(0xFFFFE066)))
                    )
                    for ((dx, h, pair) in tongues) {
                        val w = pair.first
                        val pth = Path().apply {
                            moveTo(dx - w, 3f)
                            cubicTo(dx - w * 0.9f, -h * 0.45f, dx - w * 0.25f, -h * 0.85f, dx + fl * 0.3f, -h)
                            cubicTo(dx + w * 0.35f, -h * 0.78f, dx + w * 0.9f, -h * 0.4f, dx + w, 3f)
                            close()
                        }
                        drawPath(pth, Brush.verticalGradient(listOf(Color(0xFFFFF5B4).copy(alpha = 0.85f), pair.second.second, pair.second.first), -h, 4f))
                    }
                }
            }
            // 迷你键盘 + 支架 + 玫瑰紫灰金属磨砂显示器
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFE3D9E8), Color(0xFF9E93AD)), -14f, -2f), Offset(-14f, -3.2f), Size(11.5f, 2.6f), CornerRadius(1.2f, 1.2f))
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFB5A6C2), Color(0xFF6C607A)), -11f, -1f), Offset(1.5f, -10f), Size(3.6f, 8.6f), CornerRadius(1.4f, 1.4f))
            drawRoundRect(Color(0xFF7D708C), Offset(-2.5f, -2.5f), Size(10.5f, 2.2f), CornerRadius(1.1f, 1.1f))
            val monitorPath = Path().apply { moveTo(-5.5f, -23.5f); lineTo(9.0f, -21.8f); lineTo(6.8f, -6.5f); lineTo(-7.2f, -7.8f); close() }
            val mCols = if (fireAmt > 0.1f) listOf(Color(0xFFF5B89E), Color(0xFF9F7A8F), Color(0xFF4C3D54)) else listOf(Color(0xFFD4C2DC), Color(0xFF8F7F9E), Color(0xFF4B4159))
            drawPath(monitorPath, Brush.linearGradient(mCols, Offset(-6f, -24f), Offset(9f, -7f)))
            val glowCol = when {
                successAmt > 0.2f -> Color(0xFF4ADE80).copy(alpha = 0.85f * successAmt)
                fireAmt > 0.1f -> Color(0xFFFF9843).copy(alpha = 0.85f * fireAmt)
                else -> Color(0xFF82C8FF).copy(alpha = 0.65f)
            }
            drawLine(glowCol, Offset(-6.2f, -22.5f), Offset(-7.6f, -8.4f), strokeWidth = 1.8f, cap = StrokeCap.Round)
            drawCircle(Color(0xFF2A2034).copy(alpha = 0.55f), 1.3f, Offset(3.2f, -13.5f))
        }
    }

    private fun draw3DFrozenSweatDrop(scope: DrawScope, sd: SweatDrop, d: Float) {
        scope.withTransform({
            translate(sd.x, sd.y)
            scale(d, d, Offset.Zero)
        }) {
            val pth = Path().apply {
                moveTo(0f, -6.2f)
                cubicTo(4.2f, -1.2f, 4.4f, 4.6f, 0f, 5.2f)
                cubicTo(-4.4f, 4.6f, -4.2f, -1.2f, 0f, -6.2f)
                close()
            }
            val cols = if (sd.frozen > 0.5f) {
                listOf(Color.White.copy(alpha = sd.alpha), Color(0xFFD2F2FF).copy(alpha = sd.alpha), Color(0xFF7DD3FC).copy(alpha = sd.alpha), Color(0xFF38BDF8).copy(alpha = sd.alpha))
            } else {
                listOf(Color(0xFFE0F7FF).copy(alpha = sd.alpha), Color(0xFF7DD3FC).copy(alpha = sd.alpha), Color(0xFF2B9DF4).copy(alpha = sd.alpha), Color(0xFF1D74D8).copy(alpha = sd.alpha))
            }
            drawPath(pth, Brush.radialGradient(cols, Offset(-1.6f, 0.5f), 6.5f))
            drawOval(Color.White.copy(alpha = 0.92f * sd.alpha), Offset(-2.3f, -1.5f), Size(1.8f, 3.8f))
            if (sd.frozen > 0.4f) {
                drawLine(Color.White.copy(alpha = 0.85f * sd.frozen * sd.alpha), Offset(-1.2f, -2.0f), Offset(1.5f, 2.2f), strokeWidth = 0.9f, cap = StrokeCap.Round)
            }
        }
    }

    /** 经典 8-bit 像素 Deal With It 黑墨镜（公共梗图点阵造型 + 3D 轻微立体浮影，零侵权！） */
    private fun draw3DCoolShades(scope: DrawScope, cx: Float, cy: Float, rollRad: Float, d: Float, alpha: Float) {
        // 26×5 像素点阵：0=透明, 1=纯黑像素, 2=经典斜格白色反光像素
        val grid = arrayOf(
            "11111111111111111111111111",
            "11212111111100112121111111",
            "01121211111000011212111110",
            "00112121110000001121211100",
            "00011111100000000111111000"
        )
        val cols = 26
        val rows = grid.size
        val cell = 1.12f
        val offX = -cols * cell * 0.5f
        val offY = -rows * cell * 0.5f

        scope.withTransform({
            translate(cx, cy)
            rotate(rollRad * 57.2958f, Offset.Zero)
            scale(d, d, Offset.Zero)
        }) {
            val shadowCol = Color.Black.copy(alpha = 0.22f * alpha)
            val blackCol = Color(0xFF0E1117).copy(alpha = alpha)
            val whiteCol = Color.White.copy(alpha = 0.96f * alpha)
            // 先铺一层轻微下移立体柔影，让像素墨镜稳稳浮贴在 3D 四角星脸上
            for (r in 0 until rows) {
                val row = grid[r]
                for (c in 0 until cols) {
                    if (row[c] != '0') {
                        drawRect(
                            color = shadowCol,
                            topLeft = Offset(offX + c * cell + 0.5f, offY + r * cell + 0.9f),
                            size = Size(cell + 0.08f, cell + 0.08f)
                        )
                    }
                }
            }
            for (r in 0 until rows) {
                val row = grid[r]
                for (c in 0 until cols) {
                    val ch = row[c]
                    if (ch == '0') continue
                    drawRect(
                        color = if (ch == '2') whiteCol else blackCol,
                        topLeft = Offset(offX + c * cell, offY + r * cell),
                        size = Size(cell + 0.06f, cell + 0.06f)
                    )
                }
            }
        }
    }

    /** 经典 12 瓣圆角菊花 Loading 转圈圈（思考/加载中挂在脑门正上方！） */
    private fun drawLoadingSpinner(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        outerR: Float,
        innerR: Float,
        strokeW: Float,
        timeSec: Float,
        isDark: Boolean
    ) {
        val spokes = 12
        val baseCol = if (isDark) Color(0xFFE5ECF5) else Color(0xFF475569)
        val headIdx = (floor(timeSec * 11.5f).toInt() % spokes + spokes) % spokes
        for (i in 0 until spokes) {
            val ang = (i.toFloat() / spokes) * (PI.toFloat() * 2f) - PI.toFloat() * 0.5f
            val lag = (headIdx - i + spokes) % spokes
            val frac = 1f - (lag.toFloat() / spokes)
            val a = (0.14f + 0.78f * frac * frac).coerceIn(0.14f, 0.92f)
            val cosA = cos(ang)
            val sinA = sin(ang)
            scope.drawLine(
                color = baseCol.copy(alpha = a),
                start = Offset(cx + cosA * innerR, cy + sinA * innerR),
                end = Offset(cx + cosA * outerR, cy + sinA * outerR),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }

    /** 思考形态 2：极简暖光灵感小灯泡 */
    private fun drawThinkingLightbulb(
        scope: DrawScope,
        cx: Float,
        cy: Float,
        d: Float,
        glow: Float,
        isDark: Boolean
    ) {
        val g = glow.coerceIn(0.25f, 1.15f)
        val r = 5.4f * d
        // 温暖外光晕
        scope.drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFFEB94).copy(alpha = 0.52f * g), Color.Transparent),
                center = Offset(cx, cy),
                radius = r * 2.4f
            ),
            radius = r * 2.4f,
            center = Offset(cx, cy)
        )
        // 周围 5 道极简放射小光束
        for (i in 0 until 5) {
            val ang = (-150f + i * 30f) * (PI.toFloat() / 180f)
            val cA = cos(ang); val sA = sin(ang)
            scope.drawLine(
                color = Color(0xFFFBBF24).copy(alpha = 0.72f * g),
                start = Offset(cx + cA * (r * 1.32f), cy + sA * (r * 1.32f)),
                end = Offset(cx + cA * (r * (1.72f + 0.18f * g)), cy + sA * (r * (1.72f + 0.18f * g))),
                strokeWidth = 1.15f * d,
                cap = StrokeCap.Round
            )
        }
        // 暖琥珀玻璃泡体
        scope.drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFFFEF0), Color(0xFFFFDF6E), Color(0xFFF59E0B)),
                center = Offset(cx - r * 0.25f, cy - r * 0.25f),
                radius = r * 1.1f
            ),
            radius = r,
            center = Offset(cx, cy)
        )
        // 极简金属灯座
        val baseCol = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        scope.drawRoundRect(
            color = baseCol,
            topLeft = Offset(cx - r * 0.48f, cy + r * 0.72f),
            size = Size(r * 0.96f, 2.8f * d),
            cornerRadius = CornerRadius(1.2f * d, 1.2f * d)
        )
    }

    private fun draw3DSnowballGreeting(
        scope: DrawScope,
        balls: List<CnySnowBall>,
        t: Float,
        rim: InputRimGeometry,
        isDark: Boolean,
        palette: SnowPalette
    ) {
        val d = rim.density
        if (!isDark) {
            for (b in balls) {
                if (t < b.revealAt) continue
                val appear = smoothStep01((t - b.revealAt) / 0.16f)
                var dx = b.x; var dy = b.y + (1f - appear) * 8f * d; var alpha = appear
                if (t > 4.95f + b.fallDelay) {
                    val ft = t - (4.95f + b.fallDelay)
                    dy += ft * ft * 88f * d; dx += b.fallVxDp * ft * d
                    alpha = max(0f, 1f - ft / 0.80f)
                }
                if (alpha <= 0.02f) continue
                scope.drawCircle(palette.haloLight.copy(alpha = 0.28f * alpha), b.rDp * 1.28f * d, Offset(dx + 0.6f * d, dy + 1.3f * d))
            }
        }
        for (b in balls) {
            if (t < b.revealAt) continue
            val appear = smoothStep01((t - b.revealAt) / 0.16f)
            val popScale = if (appear < 1f) (0.3f + 0.85f * sin(appear * PI.toFloat() * 0.65f)) else 1f
            var dx = b.x; var dy = b.y + (1f - appear) * 8f * d; var alpha = appear
            if (t > 4.95f + b.fallDelay) {
                val ft = t - (4.95f + b.fallDelay)
                dy += ft * ft * 88f * d; dx += b.fallVxDp * ft * d
                alpha = max(0f, 1f - ft / 0.80f)
                if (dy > rim.inputTop) alpha *= max(0f, 1f - (dy - rim.inputTop) / (10f * d))
            }
            if (alpha <= 0.02f) continue
            draw3DVolumetricSnowball(scope, dx, dy, b.rDp * popScale * d, false, b.rot, alpha, false, isDark, palette, b.rot)
        }
    }

    private fun drawSparkStar(scope: DrawScope, cx: Float, cy: Float, s: Float, color: Color) {
        if (s <= 0.5f) return
        val pth = Path().apply {
            moveTo(cx, cy - s); quadraticBezierTo(cx, cy, cx + s, cy)
            quadraticBezierTo(cx, cy, cx, cy + s); quadraticBezierTo(cx, cy, cx - s, cy)
            quadraticBezierTo(cx, cy, cx, cy - s); close()
        }
        scope.drawPath(pth, color = color)
    }

    private fun drawTextProp(scope: DrawScope, text: String, cx: Float, cy: Float, textSizePx: Float, color: Color, bold: Boolean = false, italic: Boolean = false) {
        scope.drawIntoCanvas { canvas ->
            val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                this.color = color.toArgb()
                this.textSize = textSizePx
                this.textAlign = AndroidPaint.Align.CENTER
                this.typeface = Typeface.create(
                    Typeface.DEFAULT,
                    when {
                        bold && italic -> Typeface.BOLD_ITALIC
                        bold -> Typeface.BOLD
                        italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                )
            }
            val fm = p.fontMetrics
            canvas.nativeCanvas.drawText(text, cx, cy - (fm.ascent + fm.descent) * 0.5f, p)
        }
    }
}

/**
 * Star Rim Pet ✦ 联合局域飘雪 + 3D 软糖四角星桌宠舞台（两个开关完全独立！任意单开、双开、双关零负担！）
 */
@Composable
fun StarRimPetStage(
    snowEnabled: Boolean,
    petEnabled: Boolean,
    christmasEnabled: Boolean = false,
    rim: InputRimGeometry,
    isDark: Boolean,
    accentColor: Color,
    snowBandHeightDp: Float,
    snowOpacity: Float,
    snowCustomHex: String?,
    petThemeTinted: Boolean,
    inputText: String,
    isSessionRunning: Boolean,
    isThinkingPhase: Boolean,
    latestReplyHint: String?,
    modifier: Modifier = Modifier
) {
    if (!snowEnabled && !petEnabled) return
    if (!rim.valid) return

    val snowState = remember { SeasonalSnowFieldState() }
    val petState = remember { StarPetEngineState() }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    // 使用 rememberUpdatedState 保证键盘顶起/收起、输入框增高时，帧循环与手势永远读到最新的实时顶边坐标！
    val currentRim by rememberUpdatedState(rim)
    val currentSnowEnabled by rememberUpdatedState(snowEnabled)
    val currentPetEnabled by rememberUpdatedState(petEnabled)
    val currentChristmasEnabled by rememberUpdatedState(christmasEnabled)
    val currentBandHeightDp by rememberUpdatedState(snowBandHeightDp)
    val currentLatestReplyHint by rememberUpdatedState(latestReplyHint)

    // 仅在开启小四角星时初始化 Android 13+ AGSL RuntimeShader（四角星 + 3D 绒绒磨砂雪球双着色器）
    val agslPair = remember(petEnabled) {
        if (petEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val shader = RuntimeShader(GUMMY_STAR_AGSL)
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
                shader to paint
            }.getOrNull()
        } else null
    }
    val snowballAgslPair = remember(petEnabled) {
        if (petEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val shader = RuntimeShader(SNOWBALL_MATTE_AGSL)
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
                shader to paint
            }.getOrNull()
        } else null
    }

    // 监听真实输入文本：打字雪花轻蹦 + 桌宠日常语义情绪感应
    var prevInputStr by remember { androidx.compose.runtime.mutableStateOf(inputText) }
    LaunchedEffect(inputText, snowEnabled, petEnabled, rim.valid) {
        if (inputText != prevInputStr) {
            prevInputStr = inputText
            val liveRim = currentRim
            if (liveRim.valid) {
                if (currentSnowEnabled) snowState.triggerKeystrokeBounce(liveRim, 0.95f)
                if (currentPetEnabled) petState.onInputTextChanged(inputText, liveRim, if (currentSnowEnabled) snowState else null)
            }
        }
    }

    // 监听真实会话运行 / 思考 / 完工状态
    LaunchedEffect(isSessionRunning, isThinkingPhase, petEnabled, rim.valid) {
        val liveRim = currentRim
        if (currentPetEnabled && liveRim.valid) {
            petState.onSessionRunningChanged(
                isRunning = isSessionRunning,
                isThinkingPhase = isThinkingPhase,
                latestReplyHint = currentLatestReplyHint,
                rim = liveRim,
                snow = if (currentSnowEnabled) snowState else null
            )
        }
    }

    // 单一共享帧循环：零额外线程、后台暂停自动停帧；每帧读取 currentRim 紧跟键盘动画
    var frameTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(snowEnabled, petEnabled, rim.valid) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.032f)
                lastNs = nowNs
                val liveRim = currentRim
                if (liveRim.valid) {
                    petState.christmasMode = currentChristmasEnabled
                    if (currentSnowEnabled) {
                        snowState.step(
                            dt = dt,
                            rim = liveRim,
                            bandHeightDp = currentBandHeightDp,
                            petCatchFlake = if (currentPetEnabled) { fx, fy -> petState.tryCatchSnowFlake(fx, fy, liveRim.density) } else null
                        )
                    }
                    if (currentPetEnabled) {
                        petState.step(dt, liveRim, if (currentSnowEnabled) snowState else null)
                    }
                }
                frameTick = nowNs
            }
        }
    }

    // 拖拽期间锁定触控热区 Box 坐标，避免自身 offset 位移造成本地坐标系回弹抖动
    var lockedDragOffset by remember { androidx.compose.runtime.mutableStateOf<IntOffset?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            frameTick // subscribe
            val liveRim = currentRim
            if (snowEnabled) {
                snowState.drawSnowBackLayer(this, liveRim, isDark, snowBandHeightDp, snowOpacity, snowCustomHex, christmasEnabled)
            }
            if (petEnabled) {
                petState.drawPetWorld(
                    scope = this,
                    rim = liveRim,
                    snow = if (snowEnabled) snowState else null,
                    snowEnabled = snowEnabled,
                    snowOpacity = snowOpacity,
                    snowCustomHex = snowCustomHex,
                    isDark = isDark,
                    accentColor = accentColor,
                    themeModeStar = petThemeTinted,
                    agslShader = agslPair?.first,
                    agslPaint = agslPair?.second,
                    snowballShader = snowballAgslPair?.first,
                    snowballPaint = snowballAgslPair?.second
                )
            }
            if (christmasEnabled) {
                val tSec = if (snowEnabled) snowState.stateTime else petState.stateTime
                snowState.drawChristmasFairyLights(this, liveRim, isDark, tSec)
            }
        }

        // 始终随 petEnabled 挂载的 72dp × 60dp 触控热区：Layout 阶段跟随 frameTick 零重组更新位置，
        // 底边严格止于输入框顶边 +3dp，绝不拦截聊天滚动与输入框打字点击！
        if (petEnabled) {
            val hitWidthDp = 72.dp
            val hitHeightDp = 60.dp
            val hitWidthPx = with(density) { hitWidthDp.toPx() }
            val hitHeightPx = with(density) { hitHeightDp.toPx() }
            fun computeHitOffset(): IntOffset {
                val liveRim = currentRim
                val d = liveRim.density
                val cx = if (petState.x > 0f) petState.x else (liveRim.inputLeft + liveRim.span * 0.72f)
                val cy = if (petState.y > 0f) petState.y else (liveRim.inputTop - 21f * d)
                val topPx = min(cy - 36f * d, liveRim.inputTop + 3f * d - hitHeightPx)
                return IntOffset(
                    (cx - hitWidthPx * 0.5f).roundToInt(),
                    topPx.roundToInt()
                )
            }

            Box(
                modifier = Modifier
                    .offset {
                        frameTick // 在 Layout 阶段订阅每帧刷新（零重组，实时紧跟四角星与键盘抬升）
                        lockedDragOffset ?: computeHitOffset()
                    }
                    .size(width = hitWidthDp, height = hitHeightDp)
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            lockedDragOffset = computeHitOffset()
                            val downLocal = down.position
                            var lastLocal = downLocal
                            var dragging = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        val liveRim = currentRim
                                        val liveSnow = if (currentSnowEnabled) snowState else null
                                        if (dragging) {
                                            dragging = false
                                            lockedDragOffset = null
                                            petState.onDragEnd(liveRim, liveSnow)
                                        } else {
                                            change.consume()
                                            lockedDragOffset = null
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            petState.onPoke(liveRim, liveSnow)
                                        }
                                        break
                                    }
                                    val curLocal = change.position
                                    val stepDelta = curLocal - lastLocal
                                    lastLocal = curLocal
                                    if (!dragging && (curLocal - downLocal).getDistance() > slop) {
                                        dragging = true
                                        petState.onDragStart()
                                    }
                                    if (dragging && stepDelta != Offset.Zero) {
                                        change.consume()
                                        petState.onDragDelta(stepDelta.x, stepDelta.y, currentRim)
                                    }
                                }
                            } finally {
                                lockedDragOffset = null
                                if (dragging) {
                                    petState.onDragEnd(currentRim, if (currentSnowEnabled) snowState else null)
                                }
                            }
                        }
                    }
            )
        }
    }
}

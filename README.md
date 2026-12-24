# Star Rim Pet ✦

**A zero-asset, pure 3D SDF shader gummy star companion & real-time input-rim snowfall component for Jetpack Compose (Android 13+ AGSL) and WebGL.**

**零外部图片依赖、纯数学 3D SDF 光线步进着色器驱动的「输入框边缘 3D 软糖四角星桌宠 + 实时积雪」开源动效组件（Jetpack Compose AGSL + WebGL 双端 1:1 实现）。**

<p align="center">
  <a href="https://feishanzi.github.io/star-rim-pet/"><strong>🎮 Try the Live WebGL Playground / 在线互动试玩</strong></a>
  &nbsp;·&nbsp;
  <a href="#quick-start-jetpack-compose"><strong>📱 Jetpack Compose Quick Start</strong></a>
  &nbsp;·&nbsp;
  <a href="./LICENSE"><strong>📄 MIT License</strong></a>
</p>

---

## ✨ Live Preview / 动效实录

> All previews below are rendered live in real time by pure mathematical SDF raymarching + 2D/3D spring physics — **zero sprite sheets, zero video files, zero Lottie JSONs**.

| 🎄 Christmas Tree Rigid-Body Topple<br/>真·刚体圣诞树转圈倒塌 + 原地抖雪 | 🎀 Plush Pine Wreath Peek-Through<br/>分层立体松枝红果花环钻洞 |
| :---: | :---: |
| ![Christmas Tree Topple](./assets/gifs/01_xmas_tree_topple.gif) | ![Christmas Wreath Peek](./assets/gifs/02_xmas_wreath_peek.gif) |

| 🦌 3D Matte Christmas Snow Reindeer<br/>圣诞限定 3D 软萌小鹿雪人 | 🐾 Snowball Tower Stack & Gravity Tumble<br/>3D 雪球垒雪塔与失重仰摔 |
| :---: | :---: |
| ![Christmas Snow Reindeer](./assets/gifs/03_xmas_reindeer_snowman.gif) | ![Snowball Tower Tumble](./assets/gifs/04_stack_tower_tumble.gif) |

| ⛄ 3D Snowball New Year Greeting<br/>春节 3D 小雪团堆「新年快乐」 |
| :---: |
| ![CNY Snowball Greeting](./assets/gifs/05_cny_snow_greeting.gif) |

---

## 🌟 Highlights / 核心特性

- **Pure 3D SDF Gummy Star (`AGSL RuntimeShader` & `WebGL`)**
  - Glossy clearcoat 4-point gummy star with volume-preserving 3D jelly squash (`uSquash3D`), smooth forward bend (`uBendFwd`), and real-time glass-press contact refraction (`uGlassPress`).
  - Graceful 2D Compose fallback for Android < 13 (API 26–32).
  - Supports both classic 4-color rainbow gummy mode and custom theme-tinted mode.
- **Unified Matte Snow & Velvet Material System**
  - Only the gummy star itself carries specular clearcoat; snow drifts, snowballs, Christmas snow reindeer, and the 3D Santa hat velvet/wool stay strictly matte & plush.
  - **Shoulder-first natural snowfall accumulation** (`uHeadSnow`) when snow falls from above, plus dedicated **3D front-face snow splat** (`uFaceSnow`) when a surprise gift-box snowball hits it head-on!
- **Real-Time Input-Rim Snow Physics (`SeasonalSnowOverlay.kt`)**
  - Localized snowfall band (`~1–1.5 cm`) strictly hovering above the floating composer bar.
  - 76-bin self-leveling height field (`snowBins`): every flake physically deposits snow, typing makes nearby flakes & snow bounce gently, footprints press dents into the drift, and foreground snow naturally rises over the star's lower tip.
- **Zero-Poke-Through 3D Velvet Santa Hat & Seasonal Acts**
  - 3-axis spring physics (X tail swing / Y bounce / Z yaw sway) with mathematical interior horn-tuck locking so the star's top point never pokes through the 360° lamb-wool cuff.
  - **Christmas Mode** (auto-enables Dec 24–27 or manual toggle): warm champagne fairy lights, Santa hat, rigid-body inverted-pendulum Christmas tree topple with bouncing ornaments & flat ground shadow, layered pine-and-berry wreath peek-through, 3D matte snow reindeer, gift-box surprise, and wooden sled drift.
  - **Chinese New Year Mode** (lunar Jan 1–7, verified lookup table through 2035 + `ChineseCalendar` fallback): sculpts a 3D snowball-dotted `"新年快乐"` across the input rim.
- **Two Independent Switches & Keyboard-Aware Geometry**
  - `snowEnabled` and `petEnabled` work independently (snow-only, pet-only, both, or neither with zero idle overhead).
  - Continuously tracks live `InputRimGeometry` so IME keyboard open/close and multi-line input growth keep snow and star locked to the rim.

---

## 📱 Quick Start (Jetpack Compose)

No external libraries or image resources required. Just copy the two files from [`android-compose/`](./android-compose/) into your project:

1. Copy [`StarPetOverlay.kt`](./android-compose/StarPetOverlay.kt) and [`SeasonalSnowOverlay.kt`](./android-compose/SeasonalSnowOverlay.kt) into your Android Compose module (`minSdk 26`, full AGSL 3D shaders active automatically on `Android 13 / API 33+`).
2. Measure your floating input bar's bounds inside a full-screen overlay `Box` via `onGloballyPositioned` to build an `InputRimGeometry`.
3. Drop `StarRimPetStage(...)` on top of your chat layout:

```kotlin
import com.starrimpet.compose.InputRimGeometry
import com.starrimpet.compose.StarRimPetStage

Box(modifier = Modifier.fillMaxSize()) {
    // Your chat message list + floating rounded input bar (measured into `rimGeometry`)
    YourChatScreen(...)

    StarRimPetStage(
        snowEnabled = true,
        petEnabled = true,
        christmasEnabled = true, // Optional: toggle 3D Santa hat, fairy lights & holiday acts
        rim = rimGeometry,       // Live InputRimGeometry measured from your composer card
        isDark = isDarkTheme,
        accentColor = MaterialTheme.colorScheme.primary,
        snowBandHeightDp = 74f,
        snowOpacity = 0.55f,
        snowCustomHex = null,    // Or e.g. "#F8D7E4" for pastel tinted snow
        petThemeTinted = false,  // false = classic rainbow gummy, true = matches accentColor
        inputText = currentInputText,
        isSessionRunning = isAgentWorking,
        isThinkingPhase = isAgentThinking,
        latestReplyHint = null
    )
}
```

---

## 📂 Repository Structure

```text
star-rim-pet/
├── android-compose/
│   ├── StarPetOverlay.kt        # 3D AGSL Gummy Star Pet + 3D Matte Snowballs + State Machine + StarRimPetStage
│   └── SeasonalSnowOverlay.kt   # InputRimGeometry + 76-bin Snow Drift Physics + Fairy Lights
├── docs/
│   └── index.html               # Standalone WebGL Live Playground (deployed on GitHub Pages)
├── assets/
│   └── gifs/                    # Auto-recorded live WebGL showcase GIFs
├── LICENSE                      # MIT License
└── README.md
```

---

## 🌐 Live WebGL Playground

Open **[https://feishanzi.github.io/star-rim-pet/](https://feishanzi.github.io/star-rim-pet/)** directly in your browser (or open [`docs/index.html`](./docs/index.html) locally) to:
- Poke, rapidly poke (watch out for the `bug` snowball!), or drag the 3D star across the snow rim
- Trigger all 19 animations including Christmas tree topple, wreath peek, snow reindeer, snowball tower, and New Year snowball greeting
- Customize snow color, opacity, band height, and light/dark backdrops in real time

---

## 📄 License

Released under the [MIT License with Anthropic Exclusion](./LICENSE).

> **Notice**: Free and open-source for individual developers and the community. Explicitly **excluded** from use, scraping, or training by Anthropic, PBC and its associated crawlers (`ClaudeBot`, `Claude-Web`, `anthropic-ai`, `Claude-SearchBot`, `Claude-User`) or product pipelines.

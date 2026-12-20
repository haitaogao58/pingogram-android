# Liquid-glass fork — build notes

This is a fork of [Pingogram](https://github.com/kyra-labs/pingogram-android)
(Kotlin + Jetpack Compose + TDLib), reworked with the liquid-glass material
from AiYuPlayer: miuix-blur's Backdrop pipeline (`layerBackdrop` +
`drawBackdrop`, Kyant0/AndroidLiquidGlass, Apache-2.0) so buttons, bars and
panels refract the content behind them. It is **unofficial and not affiliated
with Telegram or with Pingogram**. The app name/package are placeholders until
the owner picks the final name; do not distribute builds under the Pingogram
name.

## License

GPL-3.0, same as upstream. `LICENSE`, `LICENSE-EXCEPTION.md`, upstream
attribution and third-party notices are kept intact. Any distributed APK must
come with the corresponding source. The vendored liquid effects in
`core/ui/.../glass/liquid/` keep their Apache-2.0 attribution headers.

## Building

You need your own Telegram `api_id` / `api_hash` from
[my.telegram.org](https://my.telegram.org) (API development tools). Never
commit them, a keystore, or signing passwords — `.gitignore` already covers
`secrets.properties`, `*.keystore` and `keystore.properties`.

### GitHub Actions (the normal path)

The upstream workflows already do everything; a fork only needs repository
secrets (**Settings → Secrets and variables → Actions**):

| Secret | Used by | Notes |
| --- | --- | --- |
| `TELEGRAM_API_ID` | `ci.yml`, `release.yml` | Written into `secrets.properties` at build time. Without it CI uses placeholders (compiles, cannot log in). |
| `TELEGRAM_API_HASH` | `ci.yml`, `release.yml` | Same. |
| `SIGNING_KEYSTORE_BASE64` | `release.yml` | Base64 of the release keystore (`base64 -w0 release.jks`). Release builds fail without it; debug builds don't need it. |
| `SIGNING_KEYSTORE_PASSWORD` | `release.yml` | |
| `SIGNING_KEY_ALIAS` | `release.yml` | |
| `SIGNING_KEY_PASSWORD` | `release.yml` | |

`ci.yml` runs on push to `main` and on pull requests: sharded `check` jobs
plus a `debug-apk` job that runs `:app:assembleFossDebug` and uploads the APK
as the `pingogram-foss-debug` artifact (14-day retention). That artifact is
the installable build for device testing. Only the `foss` flavor is built
(no Google services; push via UnifiedPush or keep-connected).

### Local

```sh
cp secrets.properties.example secrets.properties   # fill in api_id / api_hash
./gradlew :app:assembleFossDebug
```

JDK 17+, Android SDK platform 37. The TDLib/NTgCalls AARs are downloaded and
SHA-verified by the build-logic plugins on first build.

## Liquid-glass layout

- `core/ui/.../glass/LiquidGlass.kt` — `GlassButton`, `GlassIconButton`,
  `GlassChip`, `GlassPanel`, `GlassBottomBar`, `GlassSlider`,
  `Modifier.liquidGlass`, backdrop infrastructure
  (`GlassBackdrop` / `LocalGlassBackdrop` / `rememberGlassBackdrop` /
  `glassBackdropSource`), and `GlassParams`/`GlassSettings` (8 tunable
  parameters, persisted as `gp_*` prefs, AiYuPlayer defaults).
- `core/ui/.../glass/liquid/` — vendored lens/vibrancy/inner-shadow effects.
- First law: never stack a highlight layer, deepened tint or blur over the
  glass surface — it eats the refraction. Thin tint, full-resolution sampling
  (`downscaleFactor = 1f`), no blur by default.
- miuix-blur declares minSdk 33; the app manifest carries
  `tools:overrideLibrary` to keep minSdk 26, and glass falls back to
  translucent gradient below API 33.

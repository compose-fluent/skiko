# Releasing skiko-winui

`skiko-winui-release.properties` pins the next release for CMP 1.13.0-alpha02:

```properties
release.version=0.153.0-alpha01
upstream.version=0.153.0
upstream.tag=v0.153.0
upstream.commit=219af4abf792da15dca1fc859af7b8a3a3ce0755
kotlinWinRT.release.version=0.1.0
```

The branch is `release-0.153.0`. It applies the official changes from `v0.150.1`
to `v0.153.0` on top of `release-0.150.1` commit
`f16ecf0be58d4c8695459a6db6fe680ece787304`. That branch already contains the
upstream commit in its ancestry; replaying the source delta restores the exact
0.153.0 baseline while retaining the WinUI adaptations and canvas-state fix.
The Skia package is `m153-e63f5d6129`. Both `winui-jvm` and `winui-mingw`
retain the shared rendering, input, accessibility, and D3D12 contracts.
Skottie follows upstream's separate module layout and is not linked into the
WinUI core runtime. Separate WinUI Skottie/Graphite publications are outside
this release.

Kotlin 2.4 and JDK 25 remain required by kotlin-winrt 0.1.0. The WinUI Kotlin
language/API levels remain 2.3/2.2. These tooling requirements are separate
from the Skiko/Skia baseline. Validation for older releases below is historical;
see the 0.153.0 release notes for this branch's validation results.

## Version and source identity

- Development builds default to `<release.version>-SNAPSHOT`.
- `-Pdeploy.release=true` selects exactly `release.version` for WinUI builds.
- `-Pskiko.version=...` remains available for local/snapshot consumers. In release
  mode it must match the committed release version.
- The shared Skiko build version, WinUI jars, KLIBs, POMs, and runtime dependency
  versions use the same resolver. WinUI builds no longer derive their default
  version from upstream's placeholder `deploy.version=0.0.0`.
- The release tag is derived as `skiko-winui/v<release.version>`. The namespace
  separates fork releases from imported upstream tags.
- Prerelease numbers may use one or more digits, including the selected
  `0.153.0-alpha01` version and the earlier `0.150.1-alpha1` release.
- Every WinUI POM records `skiko.upstream.version`, `skiko.upstream.tag`, and
  `skiko.upstream.commit`. Release POMs also record the fork release tag in SCM.
- Windows native libraries and ICU data use the directory produced by
  `unzipSkiaReleaseWindowsX64`, or the explicit `skiko.winui.windowsSkiaDir`
  override. Cached Skia versions are never selected by directory enumeration;
  changing the selected Skia package also invalidates the native build inputs.

Both `winui-jvm` and `winui-mingw` share this release identity. The Maven group is
`io.github.compose-fluent`; the complete release contains:

| Artifact | Purpose |
| --- | --- |
| `skiko-winui` | Multiplatform entry point |
| `skiko-winui-jvm` | `winui-jvm` API and WinUI integration |
| `skiko-winui-windows` | Default x64 JVM Windows native runtime |
| `skiko-winui-runtime-windows-arm64` | ARM64 JVM Windows native runtime and JNI helper |
| `skiko-winui-mingw` | `winui-mingw` / `mingwX64` KLIB |
| `skiko-winui-mingw-runtime` | MinGW runtime assets |
| `skiko-skottie-winui` | Optional multiplatform Skottie and SkSG bindings |
| `skiko-skottie-winui-jvm` | JVM bindings for Windows x64 and ARM64 |
| `skiko-skottie-winui-mingw` | Shared WinUI 3 and UWP mingwX64 bindings |

Add `io.github.compose-fluent:skiko-skottie-winui:$version` alongside the matching
core dependency. Applications select the core framework and runtime explicitly.
The existing JVM Skiko DLLs and MinGW `skiko_winui_skia.dll` include the native
entry points. Skottie classes stay in the extension jar. The BuildRepo, Maven
Local and Maven Central aggregates publish the extension once during the WinUI 3
pass. A separate `-Pskiko.winui.uwp=true` invocation skips it.

Run `:skiko:skiko-skottie:winuiJvmTest` and `:skiko:skiko-skottie:winuiMingwTest`
with `-Pskiko.winui.enabled=true`. Repeat the MinGW test with `-Pskiko.winui.uwp=true` to
exercise the AppContainer bridge.

For an ARM64 JVM, add `runtimeOnly("io.github.compose-fluent:skiko-winui-runtime-windows-arm64:$version")`
alongside the matching JVM API. The existing x64 dependency can be excluded.
The JVM selects the helper and Skiko DLL by JVM architecture, including under emulation.
Kotlin 2.4 has no `mingwArm64` target, so `winui-mingw` remains `mingwX64` only.

The Windows release workflow sets `-Pskiko.winui.publishArm64=true` for aggregate
publication. Use the same flag for local release bundles. Ordinary x64 builds need
no ARM tools. To build only the additional runtime, run
`:skiko:skikoWinuiWindowsArm64RuntimeJar` with the usual WinUI build options,
JDK 25, Windows SDK and MSVC ARM64 tools. It uses `unzipSkiaReleaseWindowsArm64`
or `-Pskiko.winui.windowsArm64SkiaDir=<extracted package>`.

The formal release uses **kotlin-winrt `0.1.0`**, now available from Maven Central.
Both `kotlinWinRT.release.version` and root `kotlinWinRT.version` select `0.1.0`.
Both backend paths must be rebuilt with this stable dependency; the earlier
`0.150.1-alpha01` rehearsal used `0.1.0-SNAPSHOT`. Publication checks inspect
both configuration and packaged POM/Gradle dependency versions; signing an old
SNAPSHOT-based bundle does not make it eligible for publication.

The upstream tag/SHA fixes the source being integrated. The final fork commit
and artifact hashes in `release-manifest.json` identify exactly what was built.
The ancestry check confirms inclusion of the baseline; it does not classify
every later commit as an upstream change or a fork change. Review the changes
relative to the selected baseline when preparing a release, especially if a
development branch has already integrated a newer upstream version.

## Integrate the selected upstream version

Perform normal integration on `winui_dev` (or an explicitly selected development
branch), preserving the fork's changes. `master` and `origin/master` are not
updated by these commands:

```powershell
git switch release-0.153.0
git fetch --no-tags https://github.com/JetBrains/skiko.git refs/tags/v0.153.0:refs/skiko-winui/upstream/v0.153.0
git rev-parse 'refs/skiko-winui/upstream/v0.153.0^{commit}'
python scripts/skiko_winui_release.py verify --fetch-upstream
```

Resolve conflicts, review the diff, and validate both backend paths before
tagging. Fetching in the verifier only updates the private
`refs/skiko-winui/upstream/...` namespace. It never merges or changes a branch.

The `verify --fetch-upstream` command checks that the official tag resolves to
the pinned SHA, that this SHA is an ancestor of the current source, and that
`dependencies.skia` matches that upstream tag. A newer Skia package is rejected
even when the pinned commit is present in the branch's merge history. Adding
`--require-tag` also requires the derived fork tag to point to HEAD and the
checkout to be clean. In GitHub Actions, publication must be running from that
exact tag, including when the workflow is dispatched manually.
`--for-publish` additionally requires the committed kotlin-winrt build version
to match the pinned stable release dependency; it includes `--require-tag`.

## CMP WinUI 1.12.1 baseline rehearsal validation

Validated on Windows x64 with JDK 25.0.4.7, Visual Studio 2026 MSVC x64 tools,
Windows SDK 10.0.26100.0, Kotlin 2.4.0, and kotlin-winrt 0.1.0-SNAPSHOT.

- Passed: upstream tag/SHA and Skia package verification; 25 release-tool tests.
- Passed: `winui-jvm` main/test compilation and `winui-mingw` main compilation,
  including the m150 Skia C ABI bridge.
- Passed: 9 focused JVM tests, 5 MinGW native bridge smoke tests, and the
  synthetic C++ indirect pointer parser/state tests.
- Passed: JVM signature comparison of all 411 Skia classes and companions
  against the official `org.jetbrains.skiko:skiko-awt:0.150.1` artifact.
- Passed: release-mode compilation/linking and local BuildRepo publication of
  all five `0.150.1-alpha01` components via `publishSkikoWinuiToBuildRepo`.
- Window-hosted JVM/MinGW sample smokes have not been run on this branch.
  The native bridge smoke covers adapter selection, diagnostics, and callback ABI.

Commands from the repository root (JDK 25 and NuGet CLI on PATH):

```powershell
python -m unittest discover -s scripts/tests
python scripts/skiko_winui_release.py verify --fetch-upstream
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:compileKotlinWinuiJvm :skiko:compileTestKotlinWinuiJvm :skiko:compileKotlinWinuiMingw --no-configuration-cache --no-daemon --max-workers=1
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' :skiko:runWinuiIndirectPointerNativeTests :skiko:winuiJvmTest --tests 'org.jetbrains.skiko.winui.*' :skiko:winuiMingwTest --tests 'org.jetbrains.skiko.winui.WinUIMingwNativeBridgeSmokeTest' --no-configuration-cache --no-daemon --max-workers=1
```

Maven Central now serves the kotlin-winrt `0.1.0` toolkit, runtime, authoring,
and JVM/MinGW POMs (verified on 2026-10-11). The earlier unsigned SNAPSHOT-based
artifacts remain suitable only for rehearsal and downstream integration checks.

## 0.150.1-alpha1 validation

The release includes the shared accessibility peer/provider reuse fix for both
backends. On Windows x64 with JDK 25.0.4.7, Visual Studio 2026 MSVC x64,
Windows SDK 10.0.26100.0, and stable kotlin-winrt 0.1.0:

- Passed: all 27 release-tool tests, including the first release's exact body.
- Passed: 9 focused JVM tests and the C++ indirect pointer parser/state tests.
- Passed: `runWinuiJvmSmoke`, including rendering, resize, focus, D3D12 interop,
  close, and 100 repeated UI Automation peer/provider identity checks.
- Passed: all 411 Skia JVM classes/companions match the official 0.150.1 public
  JVM signatures after the accessibility fix and dependency update.
- Passed: both source-set boundary checks, `winui-mingw` main/test compilation,
  and all 5 MinGW native bridge smoke tests with the shared accessibility fix.
- The window-hosted MinGW sample was not run for this release validation.

Commands from the repository root (JDK 25 and NuGet CLI on PATH). The local run
also supplied `-Pskiko.winui.windowsSkiaDir=<unpacked m150 Skia directory>` to
reuse the verified upstream package:

```powershell
python -B -m unittest discover -s scripts/tests
python scripts/skiko_winui_release.py verify --fetch-upstream
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=false' '-Pskiko.winui.skipSamples=true' '-PkotlinWinRT.version=0.1.0' :skiko:runWinuiIndirectPointerNativeTests :skiko:winuiJvmTest --tests 'org.jetbrains.skiko.winui.*' :skiko:runWinuiJvmSmoke --no-configuration-cache --no-daemon --max-workers=1
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-PkotlinWinRT.version=0.1.0' :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:compileKotlinWinuiMingw :skiko:winuiMingwTest --tests 'org.jetbrains.skiko.winui.WinUIMingwNativeBridgeSmokeTest' --no-configuration-cache --no-daemon --max-workers=1
```

## Prepare artifacts locally

Host requirements: Windows x64, JDK 25, Visual Studio/MSVC x64 build tools,
Windows SDK 10.0.26100.0, NuGet CLI on PATH, Git, and Python 3.10 or newer. Kotlin/Native, Skia, and
WinUI dependencies are provisioned using the existing Gradle tasks.

From the repository root, after integrating the upstream baseline:

```powershell
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-Pdeploy.release=true' :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:publishSkikoWinuiToBuildRepo --no-configuration-cache --no-daemon --max-workers=1
python scripts/skiko_winui_release.py bundle --dry-run
```

This rehearsal writes `skiko/build/rehearsal/<release.version>/`, containing an
unsigned `skiko-winui-<release.version>-rehearsal.zip`, a manifest with
`dryRun=true` / `publishable=false` and the actual kotlin-winrt dependency
versions, and draft release notes. It performs no upload, creates no release
tag, and needs no publishing credentials. The `upload` command rejects these
artifacts before contacting Central.

For a formal bundle, first use published kotlin-winrt `0.1.0`, commit the final
configuration, and rebuild. Supply the signing key using the existing Gradle
environment properties:

- `ORG_GRADLE_PROJECT_signingInMemoryKeyId`
- `ORG_GRADLE_PROJECT_signingInMemoryKey`
- `ORG_GRADLE_PROJECT_signingInMemoryKeyPassword`

Run `python scripts/skiko_winui_release.py bundle` without `--dry-run` to
assemble the signed Central bundle. It rejects unsigned artifacts, a dirty
checkout, or dependencies on the unpublished toolkit SNAPSHOT. The Gradle release
publication tasks also require the pinned upstream commit to be present in HEAD.

The bundle command selects only the configured version of the nine publications
from `skiko/build/repo`, checks their POM identity and signatures' presence, and
calculates the required MD5/SHA-1 checksums. It excludes other versions and Maven
repository metadata. Central Portal performs the signature and component
validation. The output under `skiko/build/release/<release.version>/` contains:

- `skiko-winui-<release.version>-central.zip`
- `release-manifest.json`, with upstream/fork commits and artifact/bundle SHA-256
- `release-notes.md`, copied verbatim from the optional
  `docs/releases/skiko-winui-<release.version>.md`; otherwise the tool generates
  notes with the upstream source mapping. GitHub Release uses this file as its body.

Building these artifacts is not a runtime smoke test. Complete the appropriate
JVM and MinGW runtime checks before publishing and describe any remaining
limitations in the release notes. The rehearsal's manifest records the actual
packaged kotlin-winrt dependency versions; this branch uses stable 0.1.0.

## CI and publication

`.github/workflows/publish-skiko-winui.yml` has two channels:

| Trigger | Channel | Upload |
| --- | --- | --- |
| Push to `winui_dev` | Snapshot | Existing Central SNAPSHOT repository |
| Push `skiko-winui/v<release.version>` | Release | Central Portal, then GitHub Release |
| Manual dispatch | Selected channel | Only when `publish=true` |

A manual `release` dispatch with `publish=false` prepares and saves the
nonpublishable rehearsal bundle and manifest without signing or uploading to
Central. It can run before kotlin-winrt `0.1.0` is available. A manual publication must
select the matching release tag as its workflow ref. No workflow merges upstream
source during publication; it builds the checked-out source after verifying it.

Keep these existing repository secrets configured:

- `MAVEN_CENTRAL_USERNAME` / `MAVEN_CENTRAL_PASSWORD`: Central Portal user-token
  username and password.
- `MAVEN_GPG_KEY_ID` / `MAVEN_GPG_KEY_ARMOR` / `MAVEN_GPG_KEY_PASSWORD`: PGP signing.

After validation and review, commit the release source and configuration and tag
that final commit:

```powershell
git tag -a skiko-winui/v0.153.0-alpha01 -m 'skiko-winui 0.153.0-alpha01; based on Skiko 0.153.0'
python scripts/skiko_winui_release.py verify --fetch-upstream --for-publish
git branch --show-current
git push origin refs/tags/skiko-winui/v0.153.0-alpha01:refs/tags/skiko-winui/v0.153.0-alpha01
```

Verify the current branch and explicit destination before pushing. The workflow
uploads the bundle using Central Portal's `AUTOMATIC` publishing mode, records
the deployment ID, and waits for `PUBLISHED`. Only then does the separate job
create the GitHub Release and attach the bundle and manifest. Alpha/beta/RC
versions are marked as GitHub prereleases. Published versions and tags should
not be reused for changed source.

An interrupted upload must not blindly retry with a new deployment. The output
`central-deployment.json` records the accepted deployment ID. Resume checking the
same deployment with:

```powershell
python scripts/skiko_winui_release.py upload --deployment-id <existing-deployment-id>
```

This still checks the matching tag, clean checkout, manifest, and bundle hash
before using the Portal token. A timeout or `FAILED` state does not create a
GitHub Release.

## Focused validation

Release tooling tests use temporary Git repositories and mocked Portal calls:

```powershell
python -B -m unittest discover -s scripts/tests -v
```

POM generation checks require JDK 25 and the normal Gradle/plugin dependencies,
but do not compile/link the native runtime or upload anything:

```powershell
.\gradlew.bat -p skiko '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' generatePomFileForKotlinMultiplatformPublication generatePomFileForWinuiJvmPublication generatePomFileForWinuiMingwPublication generatePomFileForSkikoWinuiWindowsRuntimePublication generatePomFileForSkikoWinuiMingwRuntimePublication --no-configuration-cache --no-daemon --max-workers=1
```

Add `-Pdeploy.release=true` to check final release versions and SCM tags. This
metadata-only check does not establish that the upstream source is merged or
that signed artifacts are ready; use the verifier and bundle checks for those.

Publisher API and bundle format references:
[Central Portal API](https://central.sonatype.org/publish/publish-portal-api/),
[Central bundle upload](https://central.sonatype.org/publish/publish-portal-upload/),
[Central requirements](https://central.sonatype.org/publish/requirements/).

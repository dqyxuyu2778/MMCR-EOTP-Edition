# Build MMCR-EOTP-Edition

Use a short local checkout path. Both projects are built with Java 21, Gradle 8.14.3, NeoForge 21.1.265 and Minecraft 1.21.1. The first build needs network access to Gradle, Maven and Minecraft artifact servers. The wrapper checks the archive against the [Gradle distribution checksum](https://gradle.org/release-checksums/). Git, Python 3.10+ and a JDK 21 are required.

Build [EOTP-Core-Public](https://github.com/dqyxuyu2778/EOTP-Core-Public/blob/main/BUILDING.md) at version `0.0.270-dev` first. Put the source trees in sibling folders named `EOTP-Core-Public` and `MMCR-EOTP-Edition`, or pass `-PcoreJar=/absolute/path/to/EOTP_core-0.0.270-dev-code.jar`. Reuse the same Ice and Fire build for both.

Run these commands from the project root. Keep dependency downloads in a separate build directory outside the source tree. They are compiler inputs. Do not install that directory into Minecraft or commit its contents.

## 1. Prepare the public libraries

```sh
python tools/prepare-public-libraries.py --output ../build-inputs/edition
python tools/prepare-public-libraries.py --output ../build-inputs/edition --check
```

Use a different output directory for each project. The script defaults to `gradle/public-libraries.json`. Each key names the exact output file. Entries specify a SHA-256 digest and a public archive URL, or a parent archive and the exact path of a nested library. The parent must pass verification before extraction. The script reads third-party archives without modifying them.

To reuse an existing flat library folder, pass `--local /path/to/libraries`. Repeat this option to use additional folders. Files are matched by digest regardless of local naming. Add `--offline` to forbid downloads. `--check` only verifies existing output. Missing or changed files fail the check. If an existing file has the wrong digest, prepare a fresh directory. If a host is unavailable, the lock includes project and version links where available.

These locks cover the declared third-party compile inputs and selected test libraries. The Gradle wrapper, NeoForge, Minecraft and JUnit are resolved separately by the build. Project-to-project inputs are supplied separately. Runtime mod selection and game assets are outside the scope of these locks.

The public compile path uses [Thaumaturge 1.1.0](https://www.curseforge.com/minecraft/mc-mods/thaumaturge/files/9452543) for Minecraft 1.21.1. Edition also uses [Botania 456, snapshot 15](https://maven.blamejared.com/vazkii/botania/botania-neoforge-1.21.1/456-SNAPSHOT/) at the explicit timestamp in the lock. These choices were checked for Java compilation only. No runtime upgrade or save conversion is implied.

## 2. Prepare the dragon API once

The dragon integration uses the [public Ice and Fire CE dragon branch](https://github.com/dqyxuyu2778/IceAndFire-CE/tree/3099050d137596eb8aa40ddc745e35ed4edf9597). Both projects can use the same locally built JAR. Use a fresh checkout and the separate `gradle/iceandfire.json` lock. Its output directory supplies all three environment variables. The fork extracts Flywheel from Create itself.

```sh
python tools/prepare-public-libraries.py --lock gradle/iceandfire.json --output ../build-inputs/dragon
git clone --single-branch --branch eotp-dragons-1.21.1 https://github.com/dqyxuyu2778/IceAndFire-CE.git ../iceandfire-source
git -C ../iceandfire-source checkout --detach 3099050d137596eb8aa40ddc745e35ed4edf9597
(
  export ICEAND_FIRE_DEPS="$(cd ../build-inputs/dragon && pwd)"
  export ICEAND_FIRE_MODS="$ICEAND_FIRE_DEPS"
  export ICEAND_FIRE_LINK_LIBS="$ICEAND_FIRE_DEPS"
  cd ../iceandfire-source
  sh gradlew jar
)
```

On Windows, after preparing the dependencies and checking out the same commit, use PowerShell in a fresh shell.

```powershell
$env:ICEAND_FIRE_DEPS = (Resolve-Path -LiteralPath '../build-inputs/dragon').Path
$env:ICEAND_FIRE_MODS = $env:ICEAND_FIRE_DEPS
$env:ICEAND_FIRE_LINK_LIBS = $env:ICEAND_FIRE_DEPS
Push-Location -LiteralPath '../iceandfire-source'
try { .\gradlew.bat jar } finally { Pop-Location }
```

The expected result is `../iceandfire-source/build/libs/iceandfire-eotp-2.2.3-eotp.11.jar`. Use this JAR in the next step. The Gradle `jar` task builds the archive. The fork's full test suite has additional prerequisites documented in its own repository.

## 3. Build and run the portable tests

From the root of `MMCR-EOTP-Edition` on Linux or macOS, run

```sh
./gradlew "-PapiDir=../build-inputs/edition" "-PiceAndFireJar=../iceandfire-source/build/libs/iceandfire-eotp-2.2.3-eotp.11.jar" clean build gametestClasses
```

Use the Windows wrapper from PowerShell instead on Windows.

```powershell
.\gradlew.bat "-PapiDir=../build-inputs/edition" "-PiceAndFireJar=../iceandfire-source/build/libs/iceandfire-eotp-2.2.3-eotp.11.jar" clean build gametestClasses
```

The default dependency paths, if you omit the properties, are `libs/api/` and `libs/iceandfire-eotp.jar`. Only the filenames in the public lock are put on the third-party classpath. Use the prepared directory for this project. A directory with arbitrary game mods is unsuitable.

The source artifact is `build/libs/mmcr-eotp-edition-neoforge-mc1.21.1-0.2.6-eotp.3-code.jar`. The `apiJar` task produces the separate API for the boundary tests. The `gametestClasses` task compiles GameTest code and fixtures without launching Minecraft. No in-game results follow from this task. For the known AE2 issue, see [the measurements](docs/ae2-performance.md).

JUnit XML is under `build/test-results/test/` and the local HTML summary is under `build/reports/tests/test/index.html`. The code archive omits private resources. Do not install it in a world. No publishing or deployment task is needed.

## Troubleshooting

- If a library mirror is unavailable, use the public project link from the lock and run the preparation command with `--local`. Keep the specified version and digest intact.
- The Ice and Fire build needs all three environment variables to point to the prepared dragon directory. Check that the pinned branch exposes `com.iafenvoy.iceandfire.api.DragonBreathReceiver`.
- If Gradle reports that a remote distribution or artifact cannot be reached, check the network, proxy and JDK trust store. Gradle's `--offline` flag only works after its own caches are populated. It is independent from the library preparation script's offline mode.

#!/usr/bin/env bash
set -e

# ---------- Java 17 (Gradle 8.9 + Kotlin 1.9 break on newer JDKs like 25) ----------
JAVA17="/usr/lib/jvm/java-17-openjdk-amd64"
if [ ! -d "$JAVA17" ]; then
  echo ">> Installing JDK 17..."
  sudo apt-get update -y
  sudo apt-get install -y openjdk-17-jdk
fi
export JAVA_HOME="$JAVA17"
export PATH="$JAVA_HOME/bin:$PATH"

if ! grep -q "java-17-openjdk-amd64" "$HOME/.bashrc"; then
  echo "export JAVA_HOME=$JAVA17" >> "$HOME/.bashrc"
  echo 'export PATH=$JAVA_HOME/bin:$PATH' >> "$HOME/.bashrc"
fi

# ---------- Android SDK ----------
export ANDROID_HOME="$HOME/android-sdk"
mkdir -p "$ANDROID_HOME/cmdline-tools"

if [ ! -d "$ANDROID_HOME/cmdline-tools/latest" ]; then
  echo ">> Downloading Android command-line tools..."
  cd /tmp
  curl -sSLo cmdtools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q -o cmdtools.zip
  mv cmdline-tools "$ANDROID_HOME/cmdline-tools/latest"
  cd - > /dev/null
fi

SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"

echo ">> Accepting licenses and installing SDK packages..."
yes | "$SDKMANAGER" --licenses > /dev/null || true
"$SDKMANAGER" "platform-tools" "platforms;android-34" "build-tools;34.0.0"

echo "sdk.dir=$ANDROID_HOME" > local.properties

# ---------- Gradle wrapper (no SDKMAN needed) ----------
if [ ! -f gradlew ]; then
  echo ">> Downloading Gradle 8.9 to generate the wrapper..."
  GRADLE_DIR="$HOME/gradle-dist"
  mkdir -p "$GRADLE_DIR"
  if [ ! -d "$GRADLE_DIR/gradle-8.9" ]; then
    curl -sSLo /tmp/gradle.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip
    unzip -q -o /tmp/gradle.zip -d "$GRADLE_DIR"
  fi
  "$GRADLE_DIR/gradle-8.9/bin/gradle" wrapper --gradle-version 8.9
fi

chmod +x gradlew
echo ">> Done. Run: source ~/.bashrc && ./gradlew --stop && ./gradlew assembleRelease"
echo ">> APK: app/build/outputs/apk/release/app-release.apk"

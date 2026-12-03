#!/usr/bin/env bash
set -euo pipefail

ROOT="$(pwd)"
MEDIA="$ROOT/external/media3"
NDK="$ANDROID_HOME/ndk/26.1.10909125"

mkdir -p "$ROOT/external"

if [ ! -d "$MEDIA" ]; then
    git clone --depth 1 --branch 1.4.1 \
    https://github.com/androidx/media.git "$MEDIA"
fi

if [ ! -d "$ROOT/external/ffmpeg" ]; then
    git clone --depth 1 --branch n6.0 \
    https://github.com/FFmpeg/FFmpeg.git \
    "$ROOT/external/ffmpeg"
fi

MODULE="$MEDIA/libraries/decoder_ffmpeg/src/main"

ln -sfn "$ROOT/external/ffmpeg" "$MODULE/jni/ffmpeg"

cd "$MODULE/jni"

bash build_ffmpeg.sh \
    "$MODULE" "$NDK" linux-x86_64 21 \
    mp3 mp2 aac ac3 eac3 truehd dca \
    vorbis opus flac alac amrnb amrwb \
    pcm_mulaw pcm_alaw

echo "FFMPEG AUDIO COMPILADO"

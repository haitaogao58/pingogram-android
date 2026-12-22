#!/bin/bash
# Stage 5.0: build the sing-box core AAR ported from NekoBoxForAndroid
# (MatsuriDayo/NekoBoxForAndroid, GPL-3.0). Adapted from its
# buildScript/lib/core/{get_source,init,build}.sh and libcore/{init,build}.sh:
# the vendored libcore/ Go module wraps MatsuriDayo's sing-box fork +
# libneko, fetched as sibling checkouts at the same pinned commits
# NekoBox uses, and gomobile-matsuri binds it into app/libs/libcore.aar.
# Only arm64 is bound (the shipped ABI), which keeps CI time and APK size
# down versus NekoBox's four-ABI bind.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

COMMIT_SING_BOX="aed32ee3066cdbc7d471e3e0415c5134088962df"
COMMIT_LIBNEKO="1c47a3af71990a7b2192e03292b4d246c308ef0b"

if [ -f app/libs/libcore.aar ]; then
  echo ">> app/libs/libcore.aar already present (cache), skipping core build"
  exit 0
fi

# NDK: prefer the version NekoBox pins, else whatever the runner provides.
if [ -z "${ANDROID_HOME:-}" ]; then
  ANDROID_HOME="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
fi
NDK_DIR="$ANDROID_HOME/ndk/25.0.8775105"
[ -f "$NDK_DIR/source.properties" ] || NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [ -z "$NDK_DIR" ] || [ ! -f "$NDK_DIR/source.properties" ]; then
  NDK_DIR="$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -1 || true)"
fi
if [ -z "$NDK_DIR" ] || [ ! -f "$NDK_DIR/source.properties" ]; then
  echo "Error: Android NDK not found under $ANDROID_HOME" >&2
  exit 1
fi
export ANDROID_HOME ANDROID_NDK_HOME="$NDK_DIR" NDK="$NDK_DIR"
echo ">> NDK: $NDK_DIR"
go version

# Sibling sources for libcore/go.mod replace directives
# (../../sing-box and ../../libneko relative to libcore/).
PARENT="$(dirname "$ROOT")"
fetch() {
  local dir="$1" repo="$2" commit="$3"
  if [ ! -d "$PARENT/$dir/.git" ]; then
    git clone --no-checkout "https://github.com/MatsuriDayo/$repo.git" "$PARENT/$dir"
  fi
  git -C "$PARENT/$dir" fetch --depth 1 origin "$commit" || git -C "$PARENT/$dir" fetch origin
  git -C "$PARENT/$dir" checkout -f "$commit"
}
fetch sing-box sing-box "$COMMIT_SING_BOX"
fetch libneko libneko "$COMMIT_LIBNEKO"

# gomobile-matsuri (MatsuriDayo's gomobile fork), as in libcore/init.sh.
GOPATH="$(go env GOPATH)"
export PATH="$GOPATH/bin:$PATH"
if [ ! -f "$GOPATH/bin/gomobile-matsuri" ]; then
  tmp="$(mktemp -d)"
  git clone https://github.com/MatsuriDayo/gomobile.git "$tmp/gomobile"
  git -C "$tmp/gomobile" checkout origin/master2
  (cd "$tmp/gomobile/cmd/gomobile" && go install -v)
  (cd "$tmp/gomobile/cmd/gobind" && go install -v)
  rm -rf "$tmp"
  mv "$GOPATH/bin/gomobile" "$GOPATH/bin/gomobile-matsuri"
  mv "$GOPATH/bin/gobind" "$GOPATH/bin/gobind-matsuri"
fi
GOBIND=gobind-matsuri gomobile-matsuri init

cd libcore
rm -rf .build
mkdir -p .build
export GOBIND=gobind-matsuri
"$GOPATH/bin/gomobile-matsuri" bind -v \
  -target=android/arm64 -androidapi 21 \
  -cache "$(realpath .build)" -trimpath -ldflags='-s -w' \
  -tags='with_conntrack,with_gvisor,with_quic,with_wireguard,with_utls,with_clash_api' \
  . || exit 1
rm -f libcore-sources.jar
mkdir -p ../app/libs
cp -f libcore.aar ../app/libs/
echo ">> installed app/libs/libcore.aar ($(du -h ../app/libs/libcore.aar | cut -f1))"

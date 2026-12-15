#!/bin/bash
# Installs the build toolchain into registry.suse.com/suse/sle15:15.5.
# Linux artifacts are built on SLES 15 SP5 because it has the oldest glibc (2.31) of all targets,
# so they also run on AlmaLinux 9, Ubuntu Jammy and Debian Bookworm.
# Expects JAVA_HOME=/opt/graalvm and /opt/go/bin, /opt/node/bin, /opt/graalvm/bin on PATH.
set -euo pipefail

# keep in sync with the other jobs in .github/workflows/xtracfg.yml
GRAALVM_VERSION=21
GO_VERSION=1.23.2
NODE_VERSION=20

case "$(uname -m)" in
  x86_64) GRAAL_ARCH=x64; GO_ARCH=amd64; NODE_ARCH=x64 ;;
  aarch64) GRAAL_ARCH=aarch64; GO_ARCH=arm64; NODE_ARCH=arm64 ;;
  *) echo "unsupported arch $(uname -m)"; exit 1 ;;
esac

# clang is only available as version 7, so gcc 13 is used via CC/CXX; python is for node-gyp
zypper -n --gpg-auto-import-keys install --no-recommends gcc13 gcc13-c++ make curl wget tar gzip xz git which findutils gawk sed grep diffutils file python311

mkdir -p /opt/graalvm /opt/node
curl -fsSL "https://download.oracle.com/graalvm/${GRAALVM_VERSION}/latest/graalvm-jdk-${GRAALVM_VERSION}_linux-${GRAAL_ARCH}_bin.tar.gz" | tar -xz -C /opt/graalvm --strip-components=1
curl -fsSL "https://go.dev/dl/go${GO_VERSION}.linux-${GO_ARCH}.tar.gz" | tar -xz -C /opt
NODE_DIST=$(curl -fsSL "https://nodejs.org/dist/latest-v${NODE_VERSION}.x/SHASUMS256.txt" | grep -o "node-v[0-9.]*-linux-${NODE_ARCH}.tar.xz")
curl -fsSL "https://nodejs.org/dist/latest-v${NODE_VERSION}.x/${NODE_DIST}" | tar -xJ -C /opt/node --strip-components=1

(ldd --version | head -n 1) || true
gcc-13 --version | head -n 1
java -version
go version
node --version

# the checkout belongs to the runner user, not to root
git config --global --add safe.directory /workspace

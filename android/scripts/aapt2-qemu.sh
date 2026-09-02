#!/usr/bin/env bash
export QEMU_LD_PREFIX=/usr/x86_64-linux-gnu
exec /home/ubuntu/Android/Sdk/build-tools/35.0.0/aapt2 "$@"

#!/usr/bin/env bash
# Dependency-free build + test (works with only a JDK 17+ installed).
set -euo pipefail
cd "$(dirname "$0")"
rm -rf out && mkdir out
javac -d out $(find src -name '*.java')
java -cp out dev.azmcode.ledger.LedgerTests

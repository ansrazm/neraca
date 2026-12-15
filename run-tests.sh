#!/usr/bin/env bash
# Dependency-free build + test of the Stage 1 core (works with only a JDK 17+ installed).
# This skips the Spring layer (web/, config/, repository/jdbc/, NeracaApplication) and the JUnit tests.
# Use `mvn test` to run everything, including the REST API tests.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf out && mkdir out
SRC=$(find src -name '*.java' \
    -not -path '*/web/*' -not -path '*/config/*' -not -path '*/jdbc/*' \
    -not -name 'NeracaApplication.java' -not -name '*Test.java')
javac -d out $SRC
java -cp out dev.azmcode.ledger.LedgerTests

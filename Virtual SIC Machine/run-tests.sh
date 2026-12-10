#!/bin/sh
# Compiles src + test with javac and runs every dependency-free test suite.
# Usage (from "Virtual SIC Machine/"): ./run-tests.sh
set -e
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
find src test -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -d "$OUT" @"$OUT/sources.txt"
status=0
for t in assembler.OptabTest assembler.SymtabTest assembler.MontadorTest \
         macroprocessor.DefTabTest macroprocessor.NamTabTest macroprocessor.ParsedLineTest \
         macroprocessor.MacroProcessorTest linker.LinkerPass1Test \
         virtualmachine.TestesGrupo4 virtualmachine.MaquinaSicTest main.PipelineTest; do
    printf '%-40s' "$t"
    if java -cp "$OUT" "$t" > "$OUT/log.txt" 2>&1; then
        tail -n 1 "$OUT/log.txt"
    else
        echo "FAILED"; cat "$OUT/log.txt"; status=1
    fi
done
exit $status

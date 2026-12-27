#!/usr/bin/env python3
"""Imprime los tests que fallaron, a partir de los XML de JUnit.

En una corrida larga, la línea que importa queda lejos del final del log.

Uso: failing_tests.py <directorio> [<directorio> ...]
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

STACK_LINES = 15

for directory in sys.argv[1:]:
    for path in sorted(Path(directory).rglob("TEST-*.xml")):
        for case in ET.parse(path).getroot().iter("testcase"):
            for problem in case.findall("failure") + case.findall("error"):
                print(f"### {case.get('classname')}.{case.get('name')}")
                print("\n".join((problem.text or problem.get("message") or "").splitlines()[:STACK_LINES]))

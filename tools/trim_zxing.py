#!/usr/bin/env python3
"""Собирает libs/core-3.5.3-qr.jar — только те классы ZXing, которые реально нужны FreshSGO.

Официальный libs/core-3.5.3.jar остаётся нетронутым (по нему сверяется SHA-1 с Maven Central).
Скрипт берёт его как источник, считает транзитивное замыкание ссылок от корневых классов
и кладёт в новый архив только их. Так из APK физически исчезают Aztec/PDF417/DataMatrix/
Maxicode/1D-декодеры и парсеры client/result (единственное место в ZXing, где встречаются
java.net.URI/java.net.URLDecoder).

Запуск: python tools/trim_zxing.py
"""
import os
import re
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
LIBS = os.path.join(HERE, "..", "libs")
SRC = os.path.join(LIBS, "core-3.5.3.jar")
DST = os.path.join(LIBS, "core-3.5.3-qr.jar")

# Что приложение реально импортирует (Qr.java + ScanActivity.java).
ROOTS = [
    "com/google/zxing/BarcodeFormat",
    "com/google/zxing/BinaryBitmap",
    "com/google/zxing/DecodeHintType",
    "com/google/zxing/EncodeHintType",
    "com/google/zxing/PlanarYUVLuminanceSource",
    "com/google/zxing/Result",
    "com/google/zxing/common/BitMatrix",
    "com/google/zxing/common/HybridBinarizer",
    "com/google/zxing/qrcode/QRCodeReader",
    "com/google/zxing/qrcode/QRCodeWriter",
]

# Внутренние классы (Outer$Inner) уходят вместе с внешним.
NAME_RE = re.compile(rb"com/google/zxing/[A-Za-z0-9_$]+(?:/[A-Za-z0-9_$]+)*")


def main():
    if not os.path.exists(SRC):
        sys.exit("не найден " + SRC)
    with zipfile.ZipFile(SRC) as z:
        entries = {i.filename: z.read(i.filename) for i in z.infolist()}

    classes = {n[:-6]: b for n, b in entries.items() if n.endswith(".class")}
    refs = {}
    for name, data in classes.items():
        found = set()
        for m in NAME_RE.finditer(data):
            ref = m.group().decode("ascii")
            if "$" in ref.split("/")[-1] and ref.split("$")[0] not in found:
                pass
            found.add(ref)
        refs[name] = found

    keep = set()
    queue = list(ROOTS)
    while queue:
        cur = queue.pop()
        if cur in keep or cur not in classes:
            continue
        keep.add(cur)
        for ref in refs.get(cur, ()):
            if ref not in keep and ref in classes:
                queue.append(ref)

    out = {n: b for n, b in entries.items()
           if not n.endswith(".class") and not n.endswith("/")}
    for name in sorted(keep):
        out[name + ".class"] = classes[name]

    with zipfile.ZipFile(DST, "w", zipfile.ZIP_DEFLATED) as z:
        for name in sorted(out):
            z.writestr(name, out[name])

    dropped = sorted(set(classes) - keep)
    print("всего классов:      %d" % len(classes))
    print("оставлено:          %d" % len(keep))
    print("выкинуто:           %d" % len(dropped))
    print("размер:             %d -> %d байт" % (os.path.getsize(SRC), os.path.getsize(DST)))
    print("готово:             %s" % os.path.normpath(DST))
    for prefix in ("com/google/zxing/client/result", "com/google/zxing/aztec",
                   "com/google/zxing/pdf417", "com/google/zxing/datamatrix",
                   "com/google/zxing/maxicode", "com/google/zxing/oned",
                   "com/google/zxing/multi"):
        left = [c for c in keep if c.startswith(prefix)]
        print("  %-34s осталось: %d" % (prefix, len(left)))


if __name__ == "__main__":
    main()

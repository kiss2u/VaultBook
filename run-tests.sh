#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
OUT="$PWD/tmp/vb-tests"
python3 - <<PY
import shutil, os
shutil.rmtree("$OUT", ignore_errors=True)
os.makedirs("$OUT/core")
os.makedirs("$OUT/qr")
PY

echo "== core =="
javac -encoding UTF-8 -d "$OUT/core" \
    $(find app/src/main/java/com/vaultbook/app/core -maxdepth 1 -name '*.java') \
    app/src/main/java/com/vaultbook/app/io/WebDavClient.java \
    app/src/main/java/com/vaultbook/app/io/RawHttp.java \
    app/src/main/java/com/vaultbook/app/ui/JpegPass.java \
    app/src/main/java/com/vaultbook/app/ui/OtpRowMetrics.java \
    app/src/main/java/com/vaultbook/app/core/CropGeometry.java \
    tests/CoreTest.java tests/ScanFxTest.java tests/ScanImages.java tests/ScanRealisticTest.java tests/CaptureWaitTest.java tests/CropGeometryTest.java tests/FlowTest.java tests/DraftStashTest.java tests/WebDavClient2T.java tests/BioCryptoTest.java tests/BioErrorTest.java tests/FieldValidateTest.java tests/JpegPassTest.java tests/PreviewScaleTest.java tests/CameraSizesTest.java tests/CameraFocusTest.java tests/PreviewAspectTest.java tests/PreviewMatrixTest.java tests/MergeTest.java tests/OtpRowLayoutTest.java tests/OtpPersistTest.java \
    tests/SearchTest.java tests/AssociationTest.java tests/OtpFlowTest.java tests/UpdateCheckTest.java tests/LangTest.java \
    2>&1 | grep -v -E 'warning|Note' || true
java -cp "$OUT/core" CoreTest | tail -1
java -cp "$OUT/core" ScanFxTest | tail -1
java -cp "$OUT/core" ScanRealisticTest | tail -1
java -cp "$OUT/core" CaptureWaitTest | tail -1
java -cp "$OUT/core" CropGeometryTest | tail -1
java -cp "$OUT/core" FlowTest | tail -1
java -cp "$OUT/core" DraftStashTest | tail -1
java -cp "$OUT/core" com.vaultbook.app.core.BioCryptoTest | tail -1
java -cp "$OUT/core" com.vaultbook.app.core.BioErrorTest | tail -1
java -cp "$OUT/core" FieldValidateTest | tail -1
java -cp "$OUT/core" JpegPassTest | tail -1
java -cp "$OUT/core" PreviewScaleTest | tail -1
java -cp "$OUT/core" CameraSizesTest | tail -1
java -cp "$OUT/core" CameraFocusTest | tail -1
java -cp "$OUT/core" PreviewAspectTest | tail -1
java -cp "$OUT/core" PreviewMatrixTest | tail -1
java -cp "$OUT/core" MergeTest | tail -1
java -cp "$OUT/core" OtpRowLayoutTest | tail -1
java -cp "$OUT/core" OtpPersistTest | tail -1
java -cp "$OUT/core" SearchTest | tail -1
java -cp "$OUT/core" AssociationTest | tail -1
java -cp "$OUT/core" OtpFlowTest | tail -1
java -cp "$OUT/core" UpdateCheckTest | tail -1
java -cp "$OUT/core" LangTest | tail -1

echo "== qr =="
QR_CP="app/libs/zxingcpp-classes.jar:app/libs/kotlin-stdlib-2.4.20.jar"
javac -encoding UTF-8 -cp "$QR_CP" -d "$OUT/qr" \
    app/src/main/java/com/vaultbook/app/core/ImageSample.java \
    app/src/main/java/com/vaultbook/app/core/Lang.java \
    $(find app/src/main/java/com/vaultbook/app/core/qr -name '*.java') \
    tests/qr/QrTest.java tests/qr/DecodeTest.java tests/qr/YuvFrameDecodeTest.java tests/qr/QrBudgetTest.java tests/qr/QrFastTest.java tests/qr/QrRealImageTest.java tests/qr/QrRescueTest.java tests/qr/ZxingCppTest.java tests/qr/BinarizeTest.java 2>&1 | grep -v -E 'warning|Note' || true
java -cp "$OUT/qr:$QR_CP" QrTest | tail -1
java -cp "$OUT/qr:$QR_CP" DecodeTest | tail -1
java -cp "$OUT/qr:$QR_CP" YuvFrameDecodeTest | tail -1
java -cp "$OUT/qr:$QR_CP" QrBudgetTest
java -cp "$OUT/qr:$QR_CP" QrFastTest
java -cp "$OUT/qr:$QR_CP" QrRealImageTest
java -cp "$OUT/qr:$QR_CP" QrRescueTest
java -cp "$OUT/qr:$QR_CP" ZxingCppTest
java -cp "$OUT/qr:$QR_CP" BinarizeTest

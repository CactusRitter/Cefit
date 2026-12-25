# Uso: bash sembrar.sh [baja|igual|sube|semana]. Solo en emulator-5554 (ver LEEME.md).
cd "$(dirname "$0")"; ADB="adb -s emulator-5554"; PLAN=${1:-baja}
SDK="$(cygpath -u "$LOCALAPPDATA")/Android/Sdk"; BT=$(cygpath -m "$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"); PL=$(cygpath -m "$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)"); JB="/c/Program Files/Android/Android Studio/jbr/bin"; [ -d "$JB" ] || JB="$(dirname "$(which javac)")"
[ -f k.jks ] || "$JB/keytool" -genkeypair -keystore k.jks -storepass probando -keypass probando -alias a -dname CN=prueba -keyalg RSA -validity 9000 2>/dev/null
rm -rf out; mkdir out
"$JB/javac" -encoding UTF-8 -nowarn -source 17 -target 17 -cp "$PL/android.jar" -d out src/com/ce/siembra/S.java 2>&1 | grep "error" -A3 | head -20
"$JB/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 34 --lib "$PL/android.jar" --output out $(find out -name "*.class") 2>&1 | grep -i error | head
for P in com.sec.android.app.shealth com.renpho.health com.hevy; do
  sed "s/PAQUETE/$P/" AndroidManifest.xml > out/AndroidManifest.xml
  "$BT/aapt2.exe" link -I "$PL/android.jar" --manifest out/AndroidManifest.xml -o out/p.apk 2>&1 | head -4
  "$JB/jar" uf out/p.apk -C out classes.dex; "$BT/zipalign.exe" -f 4 out/p.apk "out/$P.apk"; "$JB/java" -jar "$BT/lib/apksigner.jar" sign --ks k.jks --ks-pass pass:probando "out/$P.apk" 2>/dev/null
  $ADB install -r "out/$P.apk" 2>&1 | tail -1
  for W in WEIGHT BODY_FAT STEPS SLEEP HEART_RATE EXERCISE TOTAL_CALORIES_BURNED; do $ADB shell pm grant $P android.permission.health.WRITE_$W < /dev/null; done
  $ADB logcat -c; $ADB shell am start -n "$P/com.ce.siembra.S" --es plan "$PLAN" < /dev/null > /dev/null
  for i in $(seq 30); do sleep 1; R=$($ADB logcat -d -s SIEMBRA < /dev/null | grep -E "listo|solo en|Exception" | tail -1); [ -n "$R" ] && break; done; echo "$P: ${R:-sin respuesta}"
done

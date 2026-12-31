#!/bin/sh
# no emulador: a versao com a chave antiga aceita a nova por cima, e o app se atualiza sozinho
set -ex
P=br.rafael.figurinhas
A="$P/.MainActivity"
mkdir -p telas
versao() { adb shell dumpsys package $P | grep -m1 versionCode | sed 's/.*versionCode=\([0-9]*\).*/\1/'; }
vivo() { sleep 5; adb shell pidof $P; }

trap 'adb shell run-as $P cat files/diag.log; adb logcat -d -b events | grep -a "am_kill.*$P"' EXIT

adb root; adb wait-for-device; sleep 3
adb install antiga.apk
adb shell am start -W -n $A; vivo
adb shell "echo guardado > /data/data/$P/files/prova.txt"
adb install -r figurinhas.apk
adb shell cat /data/data/$P/files/prova.txt | grep guardado
adb shell am start -W -n $A; vivo
adb uninstall $P

# instala a versao nova sem nenhum toque, so com o app fechado
adb install teste.apk
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
adb push teste-nova.apk /data/local/tmp/nova.apk
adb shell am start -W -n $A; vivo
adb shell run-as $P mkdir -p files
adb shell run-as $P cp /data/local/tmp/nova.apk files/nova.apk
DE=$(versao)
adb shell am start -S -W -n $A --es demo_instalar nova.apk; sleep 8
[ "$(versao)" = "$DE" ]
adb shell input keyevent HOME
for i in $(seq 1 40); do [ "$(versao)" = "$DE" ] || break; sleep 3; done
[ "$(versao)" -gt "$DE" ]
adb shell am start -W -n $A --es demo_tela Busca; sleep 2
adb exec-out screencap -p > telas/00_atualizado.png
adb shell pidof $P

# o whatsapp web roda numa tela virtual: ela tem que continuar viva com o app fechado
fundo() {
  adb logcat -b events -c
  adb shell am start -S -W -n $A --ez demo_fundo true; sleep 9
  adb shell input keyevent HOME; sleep 14
  adb shell input keyevent SLEEP; sleep 18
  adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard
  adb shell run-as $P cat files/diag.log | grep fundo | tee telas/fundo.txt
}
fundo
# no emulador recem-ligado o play services reinicia sozinho e leva junto quem acabou de abrir um webview
if adb logcat -d -b events | grep -a "am_kill.*$P,.*depends on provider"; then adb shell pm clear $P; fundo; fi
[ "$(grep -c 'visible' telas/fundo.txt)" -gt 4 ]
trap - EXIT
adb uninstall $P

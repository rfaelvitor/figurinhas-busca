#!/bin/sh
# roda no emulador do CI: instala, carrega dados de teste e tira print de cada tela
set -x
P=br.rafael.figurinhas
A="$P/.MainActivity"
mkdir -p telas
adb install -r teste.apk
adb shell run-as $P mkdir -p files
adb push demo.zip /data/local/tmp/demo.zip
adb shell run-as $P cp /data/local/tmp/demo.zip files/demo.zip
adb shell settings put global window_animation_scale 0
adb shell cmd locale set-app-locales $P --locales pt-BR
foto() { sleep "$2"; timeout 30 adb exec-out screencap -p > "telas/$1.png"; }
abrir() { timeout 40 adb shell am start -S -W -n $A "$@"; }

abrir --es demo_tela Busca; foto 01_vazio 4
abrir --es demo_tela Comecar --ei demo_passo 0; foto 02_comeco 2
abrir --es demo_tela Comecar --ei demo_passo 1; foto 03_comeco_favoritas 3
abrir --es demo_tela Conectar; foto 04_numero 3
abrir --es demo_tela Conectar --es demo_sync codigo; foto 05_codigo 3
abrir --es demo_importar demo.zip --es demo_usadas 003_s.webp,007_s.webp,001_s.webp,010_s.webp,014_s.webp --es demo_tela Comecar --ei demo_passo 2; foto 06_comeco_pacotes 4
abrir --es demo_tela Comecar --ei demo_passo 3; foto 07_comeco_automatico 3
abrir --es demo_tela Busca --es demo_recentes bom_dia,pix; foto 08_busca 5
timeout 10 adb shell input swipe 540 1100 540 700 300; foto 09_busca_rolada 3
abrir --es demo_tela Busca --es demo_q gato_comendo; foto 10_resultado 8
abrir --es demo_tela Busca --es demo_q xyzqw; foto 11_nada 4
abrir --es demo_tela Busca --es demo_sync fim; foto 12_recado 2
abrir --es demo_tela Busca --es demo_sync erro; foto 13_erro 2
abrir --es demo_tela Ajustes; foto 14_ajustes 4
timeout 10 adb shell input swipe 540 1900 540 500 300; foto 15_ajustes_meio 2
timeout 10 adb shell input swipe 540 1900 540 300 300; foto 16_ajustes_fim 2
abrir --es demo_tela IA; foto 17_ia 3
abrir --es demo_tela Sugerir --es demo_texto nossa_que_dia_incrivel_no_trabalho_hoje_adorei_ficar_3_horas_em_reuniao; foto 18_responder 5
abrir --es demo_tela Busca --es demo_sync copiando; foto 19_buscando 4
abrir --es demo_tela Busca --es demo_sync esperando; foto 20_favorite 4
# como fica no dia a dia, com tudo conectado
abrir --ez demo_pronto true --es demo_tela Busca; foto 21_pronto 4
abrir --ez demo_pronto true --es demo_tela Busca --es demo_q gato; foto 22_pronto_resultado 6
abrir --ez demo_pronto true --es demo_tela Ajustes; foto 23_pronto_ajustes 3
abrir --ez demo_pronto true --es demo_tela Busca --es demo_sync fim; foto 24_pronto_recado 2
abrir --ez demo_pronto true --es demo_tela Busca --es demo_q festa --es demo_sync versao; foto 29_pronto_versao 3
adb shell cmd uimode night yes
abrir --es demo_tela Comecar; foto 25_escuro_comeco 2
abrir --ez demo_pronto true --es demo_tela Busca; foto 26_escuro_busca 5
abrir --ez demo_pronto true --es demo_tela Ajustes; foto 27_escuro_ajustes 4
abrir --es demo_tela Conectar --es demo_sync codigo; foto 28_escuro_codigo 3
adb shell cmd uimode night no
timeout 20 adb shell run-as $P cat files/diag.log > telas/diag.txt
timeout 20 adb logcat -d -s AndroidRuntime:E > telas/erros.txt
exit 0

#!/bin/bash
# Scénario à la télécommande dans l'émulateur ; captures dans /tmp/out
A=fr.demain.backstage.tv; O=/tmp/out; mkdir -p $O
k(){ adb shell input keyevent "$@"; }; shot(){ adb exec-out screencap -p > $O/$1.png; }
start(){ adb shell am start -n $A/fr.demain.backstage.MainActivity -e url http://10.0.2.2:8000/test.html; }
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb logcat -c; adb shell dumpsys webviewupdate | head -8 > $O/webview.txt
start; sleep 25; shot 01_accueil
adb shell dumpsys gfxinfo $A reset > /dev/null
for i in 1 2 3; do k 22; sleep .4; done; for i in 1 2 3; do k 21; sleep .4; done
adb shell dumpsys gfxinfo $A | head -30 > $O/gfx_carrousel.txt
k 66; sleep 2; shot 02_fiche
echo "== lecture $(date +%s.%N)" >> /tmp/plex.log
k 66; sleep 1.2; shot 03_debut; sleep 5; shot 04_lecture; sleep 5; shot 05_cachees
k 19; sleep .5; k 19; sleep .3; for i in 1 2 3 4 5; do k 22; done; shot 06_apercu; sleep 3; shot 07_apres_saut
k 20; sleep .4; k 66; sleep 1; shot 08_pause; sleep 12; k 66; sleep 1; shot 09_reprise_pause
k 22; k 22; sleep .3; k 22; sleep .3; shot 10_btn; k 66; sleep 1; k 20; k 20; sleep .3; shot 11_soustitres; k 66; sleep 2; shot 12_st_actif; sleep 3; shot 12b_st; sleep 5; shot 12c_st_caches; k 22; sleep .1; k 22; sleep 5; shot 12d_st_apres_saut; k 23; sleep 1
k 3; sleep 4; adb shell am force-stop $A; sleep 2
echo "== relance" >> /tmp/plex.log
start; sleep 14; shot 13_accueil2; k 66; sleep 2; k 66; sleep 5; shot 14_reprise_apres_fermeture
k 4; sleep 2; shot 15_retour; k 20; sleep .4; k 20; sleep .4; k 20; sleep 1; shot 16_grille
adb shell dumpsys gfxinfo $A reset > /dev/null
for i in 1 2 3 4 5 6; do k 20; sleep .35; done; for i in 1 2 3 4; do k 22; sleep .3; done
adb shell dumpsys gfxinfo $A | head -30 > $O/gfx_grille.txt; sleep 1; shot 17_grille_bas
k 66; sleep 1.5; shot 18_fiche2; k 66; sleep 7; shot 19_lecture2; k 4; sleep 1.5; shot 20_retour_grille
adb logcat -d | grep -iE "chromium|ExoPlayer|AndroidRuntime|MediaCodec|negflix" | tail -150 > $O/logcat.txt
cp /tmp/plex.log $O/plex.log; exit 0

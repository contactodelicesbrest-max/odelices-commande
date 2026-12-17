# O'Délices – Pertes (appli Android)

Appli tablette/téléphone pour noter les pertes du mois (produits du menu + matières premières)
et sortir un export comptable.

## Installer
1. Copier `ODelices-Pertes.apk` sur la tablette (mail, Drive, câble USB…).
2. L'ouvrir → autoriser « Installer des applis inconnues » si Android le demande.
3. Pour mettre à jour : installer le nouvel APK par-dessus (les données sont conservées).

## Utilisation
- **Saisie** : choisir la catégorie, toucher le produit, quantité, motif → Enregistrer.
- **Liste** : pertes du mois, jour par jour (✕ pour supprimer une erreur).
- **Bilan** : totaux par catégorie, motif, produit et taux de TVA.
- **Export** : rapport PDF du mois (facile à lire), fichier Excel du mois (onglets Résumé + Détail), Excel annuel, ticket pour imprimante thermique (80 ou 58 mm), et CSV brut si besoin.
  Fichiers enregistrés dans `Téléchargements/ODelices` + menu de partage (mail au comptable…).
- **Réglages** : modifier prix, coûts de revient HT, ajouter/supprimer des produits.

Les données sont stockées sur l'appareil : faire une **sauvegarde** (onglet Export) régulièrement.

## Recompiler
```
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew assembleRelease
```
L'interface est dans `app/src/main/assets/index.html`.
La clé de signature (`app/odelices-pertes.jks` + `keystore.properties`, non versionnés, à garder précieusement) doit rester la même pour pouvoir mettre à jour l'appli sans la désinstaller.

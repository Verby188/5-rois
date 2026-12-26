# Widget « Revenus AdMob »

App Android privée, indépendante de 5 Rois, avec un widget d'écran d'accueil :
revenus **aujourd'hui**, **hier** et **ce mois-ci**. Un mini-graphique montre
les 7 derniers jours (aujourd'hui en doré). Actualisation toutes les heures
environ, ou en touchant l'icône ↻.

Les montants sont le *total des revenus estimés* de la console AdMob : réseau AdMob et
réseaux de médiation (Meta), toutes applications du compte confondues, dans la devise et
le fuseau horaire du compte AdMob.

## Installation

1. **APK** : onglet *Actions* du dépôt → *Build widget AdMob* → dernier build de `main`
   → artefact `revenus-admob`. Dézippe-le et installe l'APK sur le téléphone.
2. Ouvre l'app : elle affiche le **nom du package** et l'empreinte **SHA-1** utiles à l'étape 3.
3. Dans [Google Cloud](https://console.cloud.google.com), avec un projet de ton choix :
   - active l'**AdMob API** ;
   - configure l'**écran de consentement OAuth** (type *Externe*), avec le champ d'application
     `https://www.googleapis.com/auth/admob.readonly` ;
   - passe-le **En production** : en mode *Test*, Google coupe l'accès tous les 7 jours.
     La validation par Google n'est pas nécessaire pour ton seul usage ; un avertissement
     « application non validée » s'affiche simplement à la connexion ;
   - crée un **identifiant → ID client OAuth → Android** avec le package et le SHA-1 de l'étape 2.
     Il n'y a rien à recopier dans le code.
4. Dans l'app, touche **Connecter / actualiser** et choisis le compte Google lié à AdMob.
5. Ajoute le widget : appui long sur l'écran d'accueil → *Widgets* → *Revenus AdMob*.

6. En **économie d'énergie**, Android coupe le réseau aux apps en arrière-plan. Pour que le
   widget continue de s'actualiser seul : *Paramètres → Applications → Revenus AdMob →
   Batterie → Non restreinte*.

## Confidentialité

L'accès est en lecture seule. Aucun identifiant ni montant n'est stocké dans le dépôt :
l'autorisation est gérée par Google sur le téléphone et les montants y restent.

## Compiler

Ouvre le dossier `admob-widget/` (et non la racine du dépôt) dans Android Studio, ou :

    gradle testDebugUnitTest assembleDebug

Un APK de debug est signé par une autre clé : son SHA-1 demande un second client OAuth.

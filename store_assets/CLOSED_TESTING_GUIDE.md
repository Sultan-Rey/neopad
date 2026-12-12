# Guide de Validation du Test Fermé (Closed Testing) & Accès Production — NeoPad

Ce document récapitule toutes les étapes indispensables pour franchir la phase de **Test Fermé** (*Closed Testing*) de Google Play et réussir l'examen de passage en **Production**.

---

## 1. Rappel : Liaison Produits Intégrés (In-App Purchases)

Le lien entre votre code Android et votre Play Console s'établit de manière 100 % automatique grâce à trois éléments :

| Éléments | Rôle | Valeur dans NeoPad |
| :--- | :--- | :--- |
| **Nom de package (`applicationId`)** | Relie l'application sur le téléphone à votre compte Google Play | `com.majorware.neopad` (dans `app/build.gradle.kts`) |
| **Product ID (SKU)** | Identifie l'objet unique à débloquer | Déclarés dans `BillingManager.java` :<br>• `skin_playstation_1994`<br>• `skin_atomic_purple`<br>• `skin_carbon_gold`<br>• `neopad_vip_pass` |
| **Purchase Option ID** | Formule de vente (Achat ponctuel standard) | Valeur standard : `default` (ou `buy`) |
| **Signature de l'APK/AAB** | Clé de sécurité anti-triche | Votre keystore officiel de release |

> **Bon à savoir :** 
> * Les icônes pour chaque produit intégré sont **facultatives**. Si vous n'en mettez pas, Google Play affichera l'icône principale de l'application dans le volet de paiement.
> * Pour tester gratuitement sans être débité : ajoutez votre adresse Gmail dans **Play Console > Configuration > Licence de test** (*License testing*).

---

## 2. Les Règles des 14 Jours de Test Fermé

Pour les comptes développeurs personnels, Google impose une phase d'évaluation obligatoire avant d'autoriser la publication grand public en Production :

1. **Nombre de testeurs :** Respectez le quota minimum indiqué par votre console (au moins 12 à 20 testeurs selon les comptes).
   * *Conseil :* Visez 2 ou 3 testeurs supplémentaires par précaution.
2. **Inscription active (*Opt-in*) :** Chaque testeur doit cliquer sur votre lien d'invitation (Web ou Android), accepter de devenir testeur, et télécharger l'application.
3. **14 jours consécutifs :** Le quota de testeurs doit rester inscrit sans interruption pendant 14 jours d'affilée. Si des testeurs se désinscrivent et font chuter le quota, le compteur peut être réinitialisé.
4. **Activité réelle requise :** Google vérifie les signaux d'activité. Demandez à vos testeurs d'ouvrir l'application plusieurs fois par semaine et de naviguer dans les écrans (manette, boutique, paramètres).

---

## 3. Les Pièges Mortels à Éviter (Refus « More Testing Required »)

* ❌ **Ne rien mettre à jour :** Publier un seul binaire au jour 1 et ne plus toucher à la console pendant 14 jours éveille les soupçons de Google.
  * **Solution :** Déployez au moins **une mise à jour mineure** (ex: v1.0.1 ou v1.0.2) sur le canal fermé pendant les 14 jours (correctif de texte, ajustement de sensibilité, etc.).
* ❌ **Répondre « Aucun bug, tout est parfait » au questionnaire :** C'est le motif n°1 de rejet automatique. Google attend des preuves de retours et d'améliorations.
* ❌ **Désinstallations massives :** Assurez-vous que vos testeurs gardent l'application installée jusqu'à l'approbation finale.

---

## 4. Passer à la Production (Le Questionnaire de Validation)

Au 14ᵉ jour consécutif avec le quota atteint, un bouton bleu **« Demander l'accès à la production »** (*Apply for production*) apparaît sur le tableau de bord. 

Vous devrez remplir un questionnaire. Voici les modèles de réponses rédigés spécifiquement pour **NeoPad** :

### Question 1 : À propos de votre application et de son public cible
> **Modèle de réponse :**
> « NeoPad est une application utilitaire gaming permettant de transformer un smartphone Android en une manette de jeu virtuelle réactive avec retour haptique, contrôles gyroscopiques et faible latence via Bluetooth HID et Wi-Fi. Le public cible est composé de joueurs PC, console et émulateurs à la recherche d'une solution de contrôle nomade et personnalisable via des skins virtuels. »

---

### Question 2 : Comment avez-vous recruté et géré vos testeurs ?
> **Modèle de réponse :**
> « Les testeurs ont été recrutés au sein d'une communauté de joueurs, de collègues développeurs et d'un groupe Google dédié. Ils ont rejoint le programme de test fermé en utilisant le lien officiel Google Play Store. Ils ont installé l'application sur une diversité d'appareils Android (Samsung Galaxy, Google Pixel, Xiaomi, Motorola) afin de tester la compatibilité Bluetooth HID et les performances de connexion sur différentes versions d'Android (de 9 à 14+). »

---

### Question 3 : Quels retours avez-vous reçus et qu'avez-vous amélioré ? *(Crucial)*
> **Modèle de réponse :**
> « Durant la période de 14 jours, les testeurs ont partagé leurs retours via notre canal de feedback dédié. Voici les points soulevés et les correctifs apportés :
> 1. Sensibilité des joysticks analogiques : certains testeurs trouvaient la zone morte trop sensible sur de grands écrans tactiles. Nous avons calibré la zone morte et le lissage du joystick virtuel.
> 2. Adaptation ergonomique : ajustement de la disposition des boutons en mode paysage pour les ratios d'écran 20:9 et 21:9 afin d'éviter tout conflit avec la barre de navigation système.
> 3. Boutiques de skins : vérification du bon affichage et de la fluidité du carrousel de skins et du déblocage des récompenses publicitaires.
> Une version mise à jour a été déployée sur le canal fermé pendant la période de test pour intégrer ces correctifs et valider la stabilité globale. »

---

## 5. Après la Soumission

1. **Examen par Google :** Le délai de traitement varie généralement entre **2 et 7 jours ouvrés**.
2. **Notification :** Vous recevrez un e-mail confirmant l'approbation de l'accès à la production.
3. **Publication finale :** 
   * Rendez-vous dans **Production** > **Créer une release** (ou choisissez simplement **« Promouvoir la version »** depuis votre canal de test fermé).
   * Envoyez la version en revue finale : NeoPad sera alors officiellement téléchargeable par tous sur le Google Play Store !

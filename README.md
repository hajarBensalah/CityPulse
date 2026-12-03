HotspotsEndpointITbackend : ton application Java Spring Boot.
frontend : ton application React.
data-platform/ingestion : les scripts Python qui récupèrent les données.
data-platform/spark : les traitements Spark et Sedona.
infrastructure : les fichiers nécessaires à l'infrastructure.
datasets : les données téléchargées et les fichiers de travail.
docs : la documentation du projet.

Donc :

PostgreSQL = stocker les données.

PostGIS = comprendre et manipuler les données géographiques.

3.2 Apache Kafka
Kafka est un système de transport et de stockage temporaire des événements.

Imagine que Python récupère de nouvelles données d'accidents.

Il peut envoyer ces événements à Kafka.

Ensuite, Spark pourra les lire et les traiter.

Pour simplifier :
- Python récupère les données.
- Kafka transporte et conserve les événements.
- Spark analyse les données.
- PostgreSQL conserve les résultats.
- 
- # CityPulse — Conception d’une plateforme de sécurité et de mobilité urbaine

Document de conception · 13 novembre 2026 · 3 cas d’utilisation · données ouvertes de New York

**Comment lire ce document.** Les treize sections suivent l’ordre demandé. Chaque choix est justifié, chaque limite est dite. Aucune ligne de code n’est écrite ici : on décide d’abord *quoi* construire et *pourquoi*. Les termes techniques sont expliqués avant d’être utilisés.

## 1. Présentation simple du projet et de son objectif

**CityPulse** lit des données publiques de New York (accidents de la route, plaintes au service 311, trajets de vélos en libre-service Citi Bike) pour aider un responsable de la sécurité routière ou de l’aménagement urbain à répondre à trois questions :

1. **Où les accidents se concentrent-ils, et comment cela évolue-t-il ?**
2. **Où est-il le plus risqué de circuler à vélo, compte tenu du nombre de cyclistes qui y passent ?**
3. **Où les habitants signalent-ils des problèmes d’infrastructure qui reviennent, et lesquels faut-il inspecter en premier ?**

Ce n’est ni une application CRUD, ni un tableau de bord qui affiche des statistiques. C’est une chaîne complète : récupération de données de qualité inégale, nettoyage, calcul distribué sur de gros volumes, règles métier écrites en Java, API sécurisée et carte. Chaque résultat est **expliqué** (pourquoi cette zone ?), **daté** (jusqu’à quand les données vont-elles ?) et **étiqueté** (observé, calculé ou estimé ?).

### 1.1 Les quatre étiquettes

Toute valeur affichée par la plateforme porte l’une de ces étiquettes. C’est la règle qui empêche de présenter une estimation comme une mesure.

| Étiquette | Sens | Exemple | Piège à éviter |
| --- | --- | --- | --- |
| **OBSERVÉ** | Lu tel quel dans une donnée source | « 12 accidents avec cycliste blessé dans cette cellule en 2025 » | Observé ne veut pas dire complet : seuls les accidents déclarés à la police figurent dans le fichier |
| **CALCULÉ** | Résultat d’une formule déterministe appliquée à des valeurs observées | Indice de gravité, tendance sur 12 mois, score de point chaud | Dépend de paramètres (poids, taille de cellule) : on les affiche |
| **ESTIMÉ** | Dépend d’une hypothèse ou d’un modèle | Taux de risque cycliste rapporté à l’activité Citi Bike | Jamais sans son intervalle d’incertitude ni son unité |
| **RECOMMANDÉ** | Proposition issue de règles appliquées aux trois types précédents | « Examiner ce carrefour en priorité » | Une aide à la décision, jamais un ordre |

### 1.2 Trois notions à connaître

- **Cellule H3.** H3 est un système public qui découpe la planète en hexagones de tailles emboîtées. À la résolution 9, une cellule couvre environ 0,1 km² (côté d’environ 175 m), soit quelques pâtés de maisons. Pourquoi des hexagones réguliers ? Parce qu’on compare des zones de même taille, sans l’effet trompeur d’un quartier immense face à un quartier minuscule.
- **Exposition.** La quantité de circulation à laquelle une zone est soumise (ici : l’activité cycliste). Elle sert à ne pas confondre « dangereux » et « très fréquenté ».
- **Point chaud.** Une zone où les accidents sont plus nombreux que ne le voudrait le hasard, en tenant compte de ses voisines. Ce n’est pas simplement la zone au plus gros total.

### 1.3 Ce que CityPulse ne prétend pas faire

- **Prédire les accidents futurs.** Il décrit le passé et le présent des données ; une tendance n’est pas une prévision.
- **Établir une cause.** Un point chaud, une coïncidence avec des plaintes ou un avant/après ne prouvent pas qu’un aménagement ou un comportement est responsable de quoi que ce soit.
- **Mesurer tous les cyclistes.** Le seul indicateur d’activité cycliste disponible à l’échelle de la ville est celui de Citi Bike (voir 3.3).
- **Confirmer qu’une plainte 311 correspond à un problème réel.** C’est un signalement déclaré, pas un constat.

### 1.4 Hypothèses de travail

- Territoire : les cinq boroughs de New York.
- Un développeur seul, un ordinateur portable (16 Go de mémoire conseillés), Docker Compose.
- Période d’analyse par défaut : janvier 2021 à aujourd’hui. Raison : le format des fichiers Citi Bike est stable depuis 2021 et le 311 est au format actuel. Les cas 1 et 3 peuvent remonter plus loin plus tard.
- Données publiques uniquement, sans donnée personnelle.
- Pas de microservices, pas de quatrième cas d’utilisation.

### 1.5 Ce que j’ai vérifié le 13 novembre 2026, et pourquoi cela change la conception

- **Collisions (accidents).** Le fichier public n’a pas été mis à jour du 11 juin à la fin octobre 2026, d’après la presse spécialisée (Streetsblog, 9 septembre). Les mises à jour ont repris : la fiche du portail indique une dernière mise à jour le 12 novembre 2026, pour environ 2,31 millions de lignes et 29 colonnes. Selon une issue GitHub d’un outil tiers (29 octobre), les identifiants sont passés de numériques à alphanumériques et la base a été retraitée. *Conséquence :* l’architecture doit détecter la **fraîcheur** d’une source et la **dérive de schéma**, et la couverture réelle de juin à octobre 2026 est **à vérifier par profilage** dès la première ingestion.
- **Plaintes 311.** Depuis décembre 2025, le jeu est scindé en deux : 2010–2019 et 2020–présent (plus de 40 millions de lignes avant la scission). À l’affichage, « Complaint Type » devient « Problem » et « Descriptor » devient « Problem Detail », mais les noms côté API restent identiques ; trois colonnes sont ajoutées (Council District, Police Precinct, Additional Details).
- **Citi Bike.** Fichiers mensuels au schéma moderne (identifiant de trajet, heures de début et de fin, stations, coordonnées, type d’abonné). Les heures sont locales, les trajets de moins de 60 secondes sont retirés, et la politique de partage de Lyft interdit de republier les données comme jeu autonome : le dépôt Git ne contiendra **pas** les données.
- **Pistes cyclables.** Un jeu NYC DOT « New York City Bike Routes » existe. Je corrige donc l’affirmation contraire du guide métier précédemment lié à cette conversation.
- **Versions.** Apache Sedona 1.9.1 (compatible Spark 3.5, 4.0 et 4.1 ; Scala 2.13 pour Spark 4), Spring Boot 4.1.x (la branche 3.5 est en fin de vie depuis le 30 juin 2026), Kafka 4.x (ZooKeeper supprimé, mode KRaft seulement).

## 2. Explication métier des trois cas d’utilisation

Tous les chiffres des exemples sont **fictifs** : ils servent à comprendre, pas à décrire la vraie ville.

### 2.1 Cas 1 — Zones d’accidents fréquents et points chauds

| Point | Contenu |
| --- | --- |
| **1. Problème réel** | Les accidents sont enregistrés par centaines de milliers. La question n’est pas « combien en tout », mais **où** ils se répètent, **s’ils sont graves** et **si cela s’aggrave**. Un total par arrondissement masque les carrefours dangereux. |
| **2. Pourquoi c’est important** | Une ville traite quelques carrefours par an. Se tromper de cible, c’est laisser des blessés évitables là où l’on n’a pas regardé. |
| **3. Données** | Collisions (date, heure, coordonnées, rues, blessés et tués par catégorie d’usager), limites des quartiers (NTA), grille H3. |
| **4. Traitement** | Validation des coordonnées → affectation à une cellule et à un quartier → pondération par gravité → agrégation par cellule et par mois → test statistique de point chaud (Getis-Ord Gi\*) → regroupement de points voisins (DBSCAN) pour dessiner un contour → comparaison de fenêtres de temps. |
| **5. Exemple chiffré** | Rue A : 35 accidents sur la période (29 sans blessé, 6 avec blessés, 0 tué). Rue B : 8 accidents (3 sans blessé, 4 avec blessés, **1 tué**). Avec des poids de travail (tué = 10, blessé = 3, sans blessé = 1) : indice A = 29 + 18 = **47**, indice B = 3 + 12 + 10 = **25**. A reste devant, mais 62 % des accidents de B font un blessé ou un tué, contre 17 % pour A. Tendance de A : 8, 12, puis 15 accidents par an. |
| **6. Résultat** | Carte et classement de cellules et de rues, avec indice de gravité, part d’accidents graves, tendance, nombre d’observations et part d’accidents non localisés. |
| **7. Décision possible** | A est un problème de **fréquence** : étudier phasage des feux, visibilité, signalisation. B est un problème de **gravité** : étudier la vitesse et la protection des usagers vulnérables. L’outil dit où regarder, pas quelle solution choisir. |

*Étiquettes :* comptes **OBSERVÉS** ; indice, tendance et statistique de point chaud **CALCULÉS** (et dépendants de paramètres affichés) ; liste de zones à examiner **RECOMMANDÉE**.

### 2.2 Cas 2 — Zones dangereuses pour les cyclistes (taux de risque)

| Point | Contenu |
| --- | --- |
| **1. Problème réel** | Une zone avec 20 accidents n’est pas forcément plus dangereuse qu’une zone avec 5 : si 100 000 cyclistes passent dans la première et 5 000 dans la seconde, le risque **par cycliste** est inversé. |
| **2. Pourquoi c’est important** | Classer par nombre brut désigne les endroits les plus fréquentés et peut faire oublier de petits endroits réellement risqués. |
| **3. Données** | Accidents avec cycliste blessé ou tué (numérateur, observé) ; trajets Citi Bike par cellule (dénominateur, **proxy** d’exposition) ; compteurs de vélos du DOT pour valider le proxy ; pistes cyclables existantes (contexte). |
| **4. Traitement** | Même période et même cellule pour le numérateur et le dénominateur → taux par 10 000 « passages Citi Bike » → lissage statistique pour les petits nombres → intervalle d’incertitude → rapport au taux de référence de la ville → statut de fiabilité. |
| **5. Exemple chiffré** | **(a)** Zone X : 20 accidents, 100 000 passages, soit 0,20 pour 1 000. Zone Y : 5 accidents, 5 000 passages, soit 1,0 pour 1 000. Y est 5 fois plus risquée par passage, avec 4 fois moins d’accidents. Intervalles à 95 % (loi de Poisson) : X entre 0,12 et 0,31 ; Y entre 0,32 et 2,3 pour 1 000. L’écart se confirme, mais Y reste très incertaine. **(b)** Zone A : 10 accidents pour 1 000 trajets, soit 10 pour 1 000 ; zone B : 8 accidents pour 10 000 trajets, soit 0,8 pour 1 000. B a presque autant d’accidents, mais un risque par trajet environ 12 fois plus faible : elle n’est donc **pas** la plus risquée. |
| **6. Résultat** | Classement et carte des zones par taux lissé, avec intervalle, nombre d’accidents, volume d’exposition et statut : *fiable*, *incertain*, *exposition insuffisante* ou *hors couverture*. |
| **7. Décision possible** | Étudier en priorité les zones où le risque est élevé **et** fiable. Pour une zone incertaine, collecter plus de données (comptage sur place) avant d’investir. |

*Étiquettes :* accidents **OBSERVÉS** ; exposition et taux **ESTIMÉS**. Ce n’est pas une probabilité par trajet : les accidents concernent tous les cyclistes, l’exposition seulement ceux de Citi Bike.

### 2.3 Cas 3 — Plaintes des citoyens (service 311)

| Point | Contenu |
| --- | --- |
| **1. Problème réel** | Des dizaines de milliers de plaintes de types variés. Une plainte isolée ne prouve rien ; ce qui compte, c’est ce qui **se répète** au même endroit. |
| **2. Pourquoi c’est important** | Les plaintes signalent des dangers avant qu’ils ne blessent (piste bloquée, nid-de-poule, signalisation défaillante). Elles aident à répartir des inspections limitées. |
| **3. Données** | Plaintes 311 (type, détail, dates d’ouverture et de clôture, agence, coordonnées), table de correspondance vers une taxonomie CityPulse, grille H3, pistes cyclables. |
| **4. Traitement** | Nettoyage (dates, coordonnées, doublons) → catégorisation → agrégation par cellule, semaine et catégorie → comparaison à l’historique de la cellule → détection de récurrence (pic récent ou problème chronique) → délai de traitement. |
| **5. Exemple chiffré** | 25 plaintes « piste cyclable bloquée » en 2 semaines dans une zone dont la moyenne historique est de 3 par quinzaine : c’est environ 8 fois la normale, très improbable par simple hasard. Mais si ces 25 plaintes se répartissent sur 25 rues, c’est un phénomène **diffus** (règle de livraison, saison). Si elles se concentrent sur 3 pâtés de maisons, c’est un **foyer** à inspecter. |
| **6. Résultat** | Tableau et carte par catégorie : volume, rapport à la normale, durée médiane de traitement, part encore ouverte, signal *pic* ou *chronique*. |
| **7. Décision possible** | Demander à l’agence concernée une inspection ou une verbalisation ciblée, ou revoir une règle (zones de livraison). Une plainte « clôturée » ne signifie pas « problème réglé » : à vérifier sur le terrain. |

*Étiquettes :* plaintes **OBSERVÉES** (déclarées, non vérifiées) ; rapport à la normale et délais **CALCULÉS** ; liste d’inspection **RECOMMANDÉE**. Un quartier qui se plaint beaucoup n’est pas forcément plus mal en point : certains habitants signalent plus que d’autres.

### 2.4 Comment les trois cas se complètent

Chaque cas répond à une question et laisse une question sans réponse. Ensemble, ils se recoupent.

| Cas | Ce qu’il apporte | Ce qu’il ne peut pas dire seul |
| --- | --- | --- |
| 1. Accidents | Où des gens ont été blessés, et avec quelle gravité | Si l’endroit est risqué *par personne qui passe* |
| 2. Taux de risque | Si le risque est élevé par rapport à la fréquentation | Pourquoi (infrastructure ? comportement ?) |
| 3. Plaintes | Des signes précoces de danger, avant les blessés | Si le danger est réel et s’il a causé des accidents |

**Scénario fictif.** Dans la cellule Z : 25 plaintes de piste bloquée en 14 jours (normale : 3) ; taux de risque cycliste lissé 4 fois supérieur à la référence, avec un intervalle qui reste au-dessus de 1 ; 2 cyclistes blessés en 12 mois et un point chaud persistant trois années de suite. **Trois signaux convergent** : la zone passe en tête de la liste d’inspection. Si seul le signal 3 apparaissait, on conclurait à un problème d’usage ou de contrôle, sans preuve de danger.

Décision de conception : la plateforme **compte les signaux convergents** et affiche leurs raisons. Elle n’additionne pas des scores pondérés arbitrairement, ce qui donnerait un faux air de précision.

> **Garde-fous.** Corrélation n’est pas causalité. Aucun résultat ne prédit un accident futur. Chaque recommandation affiche ses entrées, ses paramètres et l’âge des données.

## 3. Données nécessaires et sources réelles

### 3.1 Les sources retenues

Liens officiels vérifiés le 13 novembre 2026 ; les nombres de lignes viennent des fiches des portails, sauf mention contraire.

| Dataset | Lien officiel | Format | Informations utiles | Cas | Limites et fréquence |
| --- | --- | --- | --- | --- | --- |
| **Motor Vehicle Collisions – Crashes** (NYC Open Data, NYPD) | data.cityofnewyork.us/Public-Safety/Motor-Vehicle-Collisions-Crashes/h9gi-nx95 | API SODA, CSV, JSON, GeoJSON ; 2,31 M lignes, 29 colonnes | Date, heure, borough, latitude et longitude, rues, nombres de blessés et de tués par catégorie (dont cyclistes), facteurs déclarés | 1, 2 | Accidents déclarés à la police seulement ; coordonnées parfois absentes ; mises à jour en semaine, mais **arrêtées de juin à octobre 2026** et identifiants modifiés (voir 1.5) |
| **Motor Vehicle Collisions – Person** et **– Vehicles** | …/Motor-Vehicle-Collisions-Person/f55k-p6yu et …/Motor-Vehicle-Collisions-Vehicles/bm4k-52h4 | CSV, JSON | Type de personne (dont cycliste), gravité, type de véhicule | 2 (extension) | Même chaîne de mise à jour que Crashes : fraîcheur à contrôler séparément |
| **311 Service Requests from 2020 to Present** | data.cityofnewyork.us/Social-Services/311-Service-Requests-from-2020-to-Present/erm2-nwe9 | API SODA, CSV, JSON ; mise à jour annoncée quotidienne | Type (« Problem »), détail (« Problem Detail »), dates d’ouverture et de clôture, agence, statut, coordonnées, Council District, Police Precinct | 3 | Signalements déclarés ; coordonnées parfois absentes ; fréquence à confirmer au profilage |
| **311 Service Requests from 2010 to 2019** | …/311-Service-Requests-from-2010-to-2019/76ig-c548 | idem | Historique | 3 (si on remonte avant 2020) | Jeu figé ; libellés d’origine, à harmoniser |
| **Citi Bike System Data** | citibikenyc.com/system-data ; fichiers : s3.amazonaws.com/tripdata/index.html | CSV zippés mensuels | Identifiant de trajet, type de vélo, heures de début et de fin, station et coordonnées de départ et d’arrivée, type d’abonné | 2 | Publication mensuelle différée ; heures locales (ambiguïté aux changements d’heure) ; trajets de moins de 60 s retirés ; **licence : pas de republication** ; ne couvre que les vélos Citi Bike |
| **2020 Neighborhood Tabulation Areas (NTA)** | data.cityofnewyork.us/d/9nt8-h7nd | GeoJSON, shapefile, CSV | Contours des quartiers statistiques, borough | 1, 2, 3 | Zones statistiques, pas des quartiers « officiels » au sens courant |
| **Limites des boroughs, LION (axes de rues)** | nyc.gov/site/planning/data-maps/open-data.page (Department of City Planning) | Shapefile, geodatabase | Limites administratives, réseau de rues et nœuds | 1 (rues), 2, 3 | Versions trimestrielles ; fichiers volumineux |
| **New York City Bike Routes** (NYC DOT) | catalog.data.gov/dataset/new-york-city-bike-routes (référence), jeu sur le portail NYC Open Data | GeoJSON, shapefile | Segments de pistes, type d’aménagement, statut actif ou retiré | 2, 3 (contexte) | Inclut des segments retirés : filtrer sur le statut ; identifiant du jeu à relever sur le portail |
| **Bicycle Counts** et **Bicycle Counters** (NYC DOT) | data.cityofnewyork.us/Transportation/Bicycle-Counts/uczf-rk3c et data.cityofnewyork.us/d/smn3-rzf9 | CSV, JSON | Comptages par compteur automatique ; localisation des compteurs | 2 (validation) | Quelques compteurs seulement, heures en UTC, lacunes possibles (météo, pannes) ; fraîcheur à vérifier |

### 3.2 Vérifier que les données nécessaires existent vraiment

| Besoin | Existe ? | Verdict |
| --- | --- | --- |
| Accidents géolocalisés avec cyclistes blessés | Oui (colonnes de blessés et tués par catégorie, coordonnées) | Suffisant pour les cas 1 et 2 |
| Accidents **sans** blessé impliquant un cycliste | Partiellement (tables Person et Vehicles) | Hors périmètre par défaut ; extension possible |
| Exposition cycliste **complète** de la ville | **Non** | Proxy Citi Bike, validé par les compteurs DOT |
| Plaintes classées par type et par lieu | Oui | Suffisant pour le cas 3 |
| Réseau cyclable existant | Oui (Bike Routes) | Utilisé comme contexte |

### 3.3 Quand une donnée indispensable manque

| Manque | Alternative réaliste | Limite à afficher |
| --- | --- | --- |
| Exposition cycliste complète | **Activité Citi Bike** : départs et arrivées par cellule et par période | Elle mesure l’activité autour des stations, pas les passages dans la rue ; elle ignore les vélos personnels ; la part de Citi Bike dans la circulation à vélo varie selon les quartiers |
| Cellules sans station | Aucune imputation par défaut : statut *hors couverture* | Pas de taux. Une extrapolation modélisée peut venir plus tard, marquée ESTIMÉ et désactivée par défaut |
| Coordonnées absentes ou aberrantes | Conservées et comptées comme **non localisées** | Jamais de position inventée. Un géocodage par intersection serait une estimation marquée comme telle |
| Types de plainte instables (renommages) | Table de correspondance versionnée, construite en profilant les valeurs réelles | Les valeurs non reconnues sont rapportées, pas ignorées |

**Règle sur le proxy d’exposition.** On ne dira jamais « le nombre de trajets Citi Bike représente le trafic à vélo ». On dira « activité Citi Bike, utilisée comme indicateur imparfait d’exposition ». Sa qualité est mesurée en comparant, aux endroits et aux jours où un compteur DOT existe, l’activité Citi Bike et le comptage. Cette corrélation est affichée dans l’interface.

### 3.4 Droits et protection des données

- Citi Bike : le dépôt contient des scripts de téléchargement et des sommes de contrôle, jamais les fichiers.
- 311 : les données publiées ne contiennent pas d’information personnelle sur les demandeurs ; la plateforme n’essaie pas d’en reconstituer.
- NYC Open Data : consulter les conditions d’utilisation du portail avant toute republication.

## 4. Comparaison des architectures possibles

Quatre questions se posent. Pour chacune, je compare les options pertinentes **pour ce projet**, puis je tranche.

### 4.1 Un seul programme, un programme modulaire, ou des microservices ?

| Critère | Monolithe en couches | Monolithe modulaire | Microservices |
| --- | --- | --- | --- |
| Isolation des trois cas | Faible : les couches communes mélangent tout | Forte, si les frontières sont **vérifiées** par des tests | Très forte, par le réseau |
| Coût d’exploitation pour une personne | Faible | Faible | Élevé : déploiements multiples, supervision distribuée |
| Ajouter un cas | Touche toutes les couches | Ajoute un module | Ajoute un service et son infrastructure |
| Test | Simple mais couplé | Simple, module par module | Contrats entre services, environnement lourd |
| Risque de dérive | Élevé (tout finit par dépendre de tout) | Maîtrisé par des tests d’architecture | Élevé (incohérences entre services) |

**Choix : monolithe modulaire.** Les trois cas partagent les mêmes référentiels géographiques et la même grille de cellules ; il n’y a ni équipes indépendantes ni charge de lecture qui exigerait de monter chaque cas en puissance séparément. Le seul endroit où l’on a besoin de puissance de calcul indépendante est le **calcul lourd**, et il est déjà séparé : les jobs Spark sont des programmes distincts. Faire de l’API trois services ajouterait de la complexité sans résoudre un problème réel.

### 4.2 Comment organiser l’intérieur : couches, hexagonale ou Clean Architecture ?

| Option | Principe | Avantage ici | Inconvénient ici |
| --- | --- | --- | --- |
| Couches classiques | Contrôleur → service → accès base | Rapide à écrire | La logique métier dépend de la base : on ne la teste pas sans PostGIS |
| **Hexagonale** (ports et adaptateurs) | Le métier au centre ; tout ce qui est externe (base, web, Kafka) derrière des interfaces | Les règles de décision se testent sans Spring ni base ; PostGIS devient un adaptateur remplaçable | Plus de classes à écrire |
| Clean Architecture stricte | Quatre cercles concentriques et un vocabulaire normatif | Même idée que l’hexagonale | Cérémonie (mappings à chaque cercle) disproportionnée pour ce projet |

**Choix : hexagonale légère.** Le domaine contient les règles de décision (pondérations, lissage statistique, signaux) et ne dépend d’aucun framework. On ne convertit les objets (mapping) qu’aux frontières qui peuvent bouger : web et base.

### 4.3 Organiser le code par fonctionnalité ou par couche technique ?

| Option | Exemple | Conséquence |
| --- | --- | --- |
| Par couche | `controller/`, `service/`, `repository/` | Un nouveau cas touche chaque dossier ; les trois cas se mélangent |
| **Par fonctionnalité** | `hotspots/`, `cyclistrisk/`, `complaints/` | Chaque dossier contient ses propres couches ; un nouveau cas = un nouveau dossier |

**Choix : par fonctionnalité au niveau supérieur, hexagonal à l’intérieur.** Ce qui est vraiment commun (grille, étiquettes, fraîcheur des sources) vit dans un petit noyau partagé, volontairement minimal.

### 4.4 Côté données : lots, flux, ou les deux ?

| Option | Principe | Problème |
| --- | --- | --- |
| Lambda | Un chemin par lots et un chemin en flux, chacun avec sa propre logique | La même règle écrite deux fois diverge tôt ou tard |
| Kappa | Tout passe par un journal de flux, y compris l’historique | Rejouer des années depuis Kafka est lourd, et Kafka n’est pas une archive |
| **Lots d’abord, flux avec les mêmes transformations** | L’historique est lu depuis des fichiers ; le flux (rejeu ou incrémental) réutilise exactement les mêmes fonctions de transformation | Demande de bien isoler les transformations (voir 5.7) |

**Choix : la troisième.** C’est ce qui donne à Spark **et** à Kafka un rôle réel : un seul code de transformation, deux sources d’entrée.

## 5. Architecture finale recommandée et justification

### 5.1 Le choix en une phrase

Un **monolithe modulaire Spring Boot**, organisé par cas d’utilisation avec une architecture hexagonale à l’intérieur de chaque module, alimenté par une **plateforme de données** (ingestion Python, jobs Spark et Sedona, Kafka) découplée par des contrats de données, avec **PostGIS** comme point de rencontre.

### 5.2 Pourquoi c’est la plus adaptée

> **Note ADR-0004 (2026-12-02) :** Les jobs Spark sont écrits en **PySpark** (Python), pas en Java. Le point (b) du paragraphe ci-dessous est caduc : il n’y a pas de partage de noyau métier avec Spark. Les règles métier restent intégralement en Java dans le backend. Voir ADR-0004 dans .

1. **Deux natures de charge, deux déploiements.** Le calcul lourd est intermittent (Spark) ; la lecture est légère et continue (API). On les sépare là où cela compte, et seulement là.
2. **Les règles métier se testent seules.** Un test unitaire vérifie le lissage d’un taux sans démarrer de base ni de Spark.
3. **L’isolation est vérifiée, pas promise.** Des tests d’architecture (ArchUnit) font échouer la construction si un module en importe un autre.
4. **Peu de types de composants.** Quatre : ingestion, calcul, stockage, service. Chacun a une responsabilité que l’on peut dire en une phrase.
5. **Évolutif.** Un quatrième cas ajoute un module, un job, un schéma ; rien d’existant n’est modifié (section 11).

**Compromis acceptés, à dire en entretien.** (a) Une seule base partagée : le couplage passe par la grille de cellules, donc elle est versionnée. (b) Des jobs Spark écrits en Java sont plus verbeux qu’en Python ; je les garde en Java pour partager le noyau métier et rester cohérent avec le profil Java du projet. (c) Kafka n’est pas indispensable fonctionnellement ici : une ingestion quotidienne par lots suffirait. C’est une exigence pédagogique, et je lui donne un rôle honnête (voir 8).

### 5.3 Composants et responsabilités

| Composant | Responsabilité | Ne fait **pas** |
| --- | --- | --- |
| **Ingestion** (Python) | Télécharger, contrôler le schéma et les sommes de contrôle, mesurer la fraîcheur, écrire en `raw` ou publier dans Kafka | Aucune règle métier |
| **Kafka** | Transporter les événements de façon durable, permettre le rejeu, isoler les messages invalides (file d’erreurs) | Aucun calcul |
| **Jobs Spark + Sedona** (Java) | Nettoyer, affecter chaque point à une cellule et un quartier, agréger en faits, calculer les statistiques spatiales | Ne décident aucune priorité |
| **PostgreSQL + PostGIS** | Stocker référentiels, faits et résultats ; répondre aux requêtes spatiales de service ; produire les tuiles de carte | Ne fait pas de calcul massif |
| **Backend Spring Boot** | Règles métier (indicateurs, signaux, explications), API, sécurité, fraîcheur | Ne relit jamais les données brutes |
| **Carte web** | Afficher couches, classements et explications | Aucun calcul métier |
| **Docker Compose** | Lancer tout l’environnement de façon reproductible |  |

### 5.4 Interactions entre composants

1. L’ingestion récupère une source et vérifie qu’elle ressemble au contrat attendu. Un écart de schéma arrête le traitement avec un message clair.
2. Pour l’historique, elle écrit des fichiers `raw`. Pour le rejeu ou l’incrémental, elle publie des événements dans Kafka, chacun portant son mode d’ingestion.
3. Spark lit soit les fichiers (lots), soit Kafka (flux), applique les mêmes transformations, et produit des **faits** : des comptages par cellule, période et catégorie.
4. Un chargement idempotent dépose les faits dans PostGIS. Rejouer deux fois le même chargement donne le même état.
5. Le backend lit les faits, applique les règles métier et sert l’API. La carte consomme cette API.

### 5.5 Parcours d’une donnée

Source → ingestion → `raw` → `clean` (validée, localisée) → `curated` (faits) → PostGIS → règles métier Java → API → carte. Le détail, avec les chemins par lots et par flux, est en section 7.

### 5.6 Isolation des trois cas

| Module | Schéma PostgreSQL | Job Spark | Préfixe d’API |
| --- | --- | --- | --- |
| `hotspots` | `hotspots` | `job-collisions` | `/api/v1/hotspots` |
| `cyclist-risk` | `cyclist_risk` | `job-bikeshare-exposure` (+ `job-collisions`) | `/api/v1/cyclist-risk` |
| `complaints` | `complaints` | `job-complaints311` | `/api/v1/complaints` |

Schémas partagés : `ref` (grille, quartiers, pistes) et `ops` (exécutions, qualité, fraîcheur). **Règle : un module n’a pas le droit de lire le schéma d’un autre.** Ce qui doit être combiné passe par le module `zone-profile` (voir 10.4), qui ne contient aucune règle de calcul propre.

### 5.7 Où s’arrêtent les traitements de données, où commencent les règles métier

**Règle de frontière.** Spark et Sedona font ce qui exige les **lignes brutes** ou les **voisins spatiaux** sur toute la ville. Java fait ce qui est une **règle de décision** appliquée à des nombres déjà agrégés. Test pratique : si changer un paramètre métier (un poids, un seuil) oblige à relancer un job de plusieurs heures, la règle est au mauvais endroit.

| Calcul | Où | Pourquoi |
| --- | --- | --- |
| Validation des lignes, rejets, dédoublonnage | Spark | Volume |
| Affectation d’un point à une cellule et à un quartier | Sedona | Jointure spatiale sur des millions de lignes |
| Agrégation par cellule, période, catégorie (comptages par gravité) | Spark | Exige les lignes brutes |
| Statistique de point chaud (Gi\*), regroupement (DBSCAN) | Sedona | Exige les voisins spatiaux sur toute la ville |
| Indice de gravité (poids appliqués aux comptages) | **Java** | Poids modifiables sans relancer Spark |
| Taux de risque, lissage, intervalles, statut de fiabilité | **Java** | Règle de décision sur des comptages agrégés |
| Pic ou chronicité des plaintes, signaux convergents, explications | **Java** | Règle de décision |

### 5.8 Dépendances entre modules

```mermaid
flowchart TB
  APP["app : assemblage, sécurité, configuration"]
  ZP["zone-profile"]
  UC1["hotspots"]
  UC2["cyclist-risk"]
  UC3["complaints"]
  PF["platform : fraîcheur, exécutions, erreurs"]
  SK["shared-kernel : CellId, Period, DataNature, Provenance"]
  APP --> ZP & UC1 & UC2 & UC3
  ZP -->|"reçoit les fournisseurs de signaux par injection"| PF
  UC1 & UC2 & UC3 --> PF
  UC1 & UC2 & UC3 --> SK
  PF --> SK
  ZP --> SK
```

Lecture : les flèches vont de celui qui dépend vers celui dont il dépend. Il n’existe aucune flèche entre `hotspots`, `cyclist-risk` et `complaints`. Le noyau partagé ne contient que des types de valeur (identifiant de cellule, période, étiquette de nature, provenance), jamais de règle de calcul.

### 5.9 Tester chaque partie indépendamment

| Partie | Type de test | Outil | Infrastructure nécessaire |
| --- | --- | --- | --- |
| Domaine Java (lissage, indice, signaux) | Unitaire, y compris sur des valeurs limites | JUnit | Aucune |
| Cas d’utilisation Java | Unitaire avec ports simulés | JUnit, Mockito | Aucune |
| Adaptateur PostGIS | Intégration | Testcontainers (PostGIS) | Docker |
| Contrôleurs et sécurité | Test web par tranche | Spring Test | Aucune |
| Transformations Spark | Sur un petit jeu de données d’exemple, Spark en mode local | JUnit | Aucune |
| Chemin Kafka | Intégration | Testcontainers (Kafka) | Docker |
| Frontières entre modules | Test d’architecture | ArchUnit | Aucune |
| Contrats de données (schémas) | Test de contrat | Fichiers de schéma + tests | Aucune |

## 6. Diagramme global de l’architecture

```mermaid
flowchart LR
  subgraph SRC["Sources ouvertes NYC"]
    S1["Collisions<br/>API SODA"]
    S2["Plaintes 311<br/>API SODA"]
    S3["Citi Bike<br/>CSV mensuels"]
    S4["Référentiels<br/>NTA, LION, Bike Routes, compteurs DOT"]
  end
  subgraph ING["Ingestion Python"]
    E1["Extracteurs<br/>schéma, checksum, fraîcheur"]
  end
  K{{"Apache Kafka<br/>rejeu, incrémental, file d’erreurs"}}
  subgraph LAKE["Fichiers Parquet (volume Docker)"]
    RAW[("raw")]
    CLEAN[("clean")]
    CUR[("curated : faits")]
  end
  subgraph SP["Spark + Sedona (jobs Java)"]
    J1["Jobs par lots<br/>nettoyage, jointure spatiale, agrégation, Gi*, DBSCAN"]
    J2["Job en flux<br/>mêmes transformations"]
  end
  PG[("PostgreSQL + PostGIS<br/>ref, faits, résultats, ops")]
  subgraph APP["Spring Boot : monolithe modulaire"]
    M1["hotspots"]
    M2["cyclist-risk"]
    M3["complaints"]
    ZP["zone-profile"]
    PF["platform : fraîcheur, sécurité, erreurs"]
  end
  UI["Carte web (MapLibre)"]
  S1 & S2 & S3 & S4 --> E1
  E1 -->|"historique"| RAW
  E1 -->|"rejeu ou incrémental, étiqueté"| K
  RAW --> J1
  J1 --> CLEAN
  J1 --> CUR
  K --> J2
  J2 --> CLEAN
  J2 -->|"upsert des faits"| PG
  CUR -->|"chargement idempotent"| PG
  PG --> M1 & M2 & M3
  M1 & M2 & M3 --> ZP
  APP -->|"API REST, tuiles vectorielles"| UI
```

Lecture : les flèches pleines suivent la donnée. Deux entrées alimentent les mêmes transformations (fichiers pour l’historique, Kafka pour le flux), deux sorties mènent à PostGIS (faits agrégés), et le backend ne lit que PostGIS.

## 7. Flux de données détaillés

### 7.1 Trois modes d’arrivée des données, et aucun n’est du direct

C’est la distinction la plus importante du projet : chaque donnée porte le champ `ingestion_mode`, qui détermine ce que l’interface a le droit d’afficher.

| Mode | Origine | Passe par Kafka ? | Est-ce du temps réel ? |
| --- | --- | --- | --- |
| `backfill` | Téléchargement de l’historique en une fois (fichiers ou API) | Non | **Non.** C’est de l’historique |
| `replay` | Données historiques réémises dans Kafka à une vitesse choisie (ex. × 3 600 : une heure d’histoire par seconde) | Oui | **Non.** C’est une simulation de flux avec des données du passé. L’interface affiche un bandeau « REJEU DE DONNÉES HISTORIQUES » |
| `incremental_poll` | La source publie ses nouveautés ; on l’interroge régulièrement avec un marqueur de progression (dernière date ou dernière mise à jour vue) | Oui | **Presque, au mieux.** Le délai dépend de la source : accidents publiés en semaine avec retard, plaintes 311 annoncées comme quotidiennes |

Il n’y a **aucun flux réellement en direct** dans les trois cas d’utilisation. Citi Bike publie bien un état des stations en direct, mais aucun des trois cas n’en a besoin : il reste hors périmètre, et le mot « temps réel » n’apparaît nulle part dans l’interface. Citi Bike (fichiers mensuels) ne passe pas par Kafka : le rejouer serait artificiel.

### 7.2 Les couches de données

| Couche | Contenu | Règle |
| --- | --- | --- |
| `raw` | Copie fidèle de la source, avec somme de contrôle et date de récupération | **Immuable** : on n’y corrige rien |
| `clean` | Lignes valides, types corrects, cellule H3 et quartier ajoutés, indicateurs de qualité | Les lignes rejetées vont en quarantaine avec leur raison |
| `curated` | **Faits** : comptages par cellule, période et catégorie ; statistiques spatiales | Versionnés par exécution (`run_id`) |
| `serving` (PostGIS) | Derniers résultats, historique des exécutions, référentiels | Clés idempotentes : recharger ne duplique rien |

### 7.3 Flux A : l’historique par lots

```mermaid
flowchart LR
  A["1. Extraction<br/>téléchargement + checksum"] --> B["2. Contrôle de contrat<br/>colonnes, types, fraîcheur"]
  B -->|"écart de schéma"| X["Arrêt + alerte<br/>aucun chargement partiel"]
  B --> C["3. raw<br/>copie immuable"]
  C --> D["4. Nettoyage Spark<br/>validation, doublons"]
  D -->|"lignes invalides"| Q["Quarantaine<br/>+ raison"]
  D --> E["5. Enrichissement Sedona<br/>cellule H3 + quartier"]
  E --> F["6. Agrégation<br/>faits par cellule, période, catégorie"]
  F --> G["7. Statistiques spatiales<br/>Gi*, DBSCAN"]
  G --> H["8. Chargement idempotent<br/>PostGIS"]
  H --> I["9. Rapport d’exécution<br/>lignes lues, rejetées, produites"]
```

Chaque étape écrit son résultat avant de passer à la suivante : on peut relancer à partir de n’importe quelle étape. Le chargement final est une transaction : soit tout est chargé, soit rien ne l’est, et les résultats précédents continuent d’être servis.

### 7.4 Flux B : rejeu et incrémental par Kafka

```mermaid
sequenceDiagram
  participant S as Source ou fichiers historiques
  participant P as Producteur Python
  participant K as Kafka
  participant J as Spark Structured Streaming + Sedona
  participant D as Topic des erreurs
  participant PG as PostGIS
  S->>P: lignes, ou nouveautés depuis le dernier marqueur
  P->>K: événement + ingestion_mode + clé d’événement
  K->>J: micro-lots
  alt événement valide
    J->>J: mêmes transformations que le flux A
    J->>PG: recalcul des faits touchés puis écriture idempotente
  else événement invalide
    J->>D: événement + raison du rejet
  end
  J->>J: point de reprise (checkpoint) après écriture réussie
```

Cinq choix de conception :

1. **Topics et clés.** Un topic par source (`citypulse.collisions.v1`, `citypulse.complaints311.v1`) et un topic d’erreurs associé (`….dlq.v1`). La clé du message est l’identifiant de l’événement source, donc un même événement va toujours dans la même partition.
2. **Contrat de message.** JSON validé par un schéma versionné dans `contracts/events/`. Je n’ajoute pas de Schema Registry (Avro) : ce serait un composant de plus pour un seul producteur ; à reconsidérer si plusieurs équipes font évoluer les messages.
3. **En-têtes.** `ingestion_mode`, `source_dataset`, `source_snapshot_id`, `event_time` (date de l’accident ou de la plainte), `produced_at`. Ne pas confondre `event_time` (quand c’est arrivé) et `produced_at` (quand on l’a envoyé).
4. **Idempotence.** Livraison au moins une fois, mais **écriture idempotente** : on recalcule le fait de la cellule et de la période touchées à partir de `clean`, et on **écrase** sa valeur. On n’incrémente jamais un compteur : un rejeu ne peut donc pas compter deux fois.
5. **Arrivées tardives.** Un événement ancien recalcule simplement le fait de son mois d’origine.

### 7.5 Flux C : de PostGIS à l’écran

```mermaid
sequenceDiagram
  participant U as Responsable (navigateur)
  participant API as Spring Boot
  participant UC as Cas d’utilisation (domaine Java)
  participant PG as PostGIS
  U->>API: GET /api/v1/cyclist-risk/cells?borough=Brooklyn (JWT)
  API->>API: authentification, validation des paramètres
  API->>UC: demande (fenêtre de temps, filtres)
  UC->>PG: faits agrégés + fraîcheur des sources
  PG-->>UC: comptages par cellule et période
  UC->>UC: lissage, intervalles, statut de fiabilité, raisons
  UC-->>API: résultats étiquetés (nature, intervalle, méthode, fraîcheur)
  API-->>U: JSON + bandeau de fraîcheur
```

Toute réponse contient les mêmes champs de provenance : `nature` (OBSERVÉ, CALCULÉ, ESTIMÉ, RECOMMANDÉ), `method_version`, `run_id`, `data_as_of` (date de la dernière donnée de la source) et `ingestion_mode`. Les tuiles de carte sont produites directement par PostGIS pour éviter de transformer des milliers de géométries en Java.

### 7.6 Que se passe-t-il quand ça casse ?

| Étape | Incident typique | Réaction prévue |
| --- | --- | --- |
| Extraction | Source indisponible ou lente | Nouvelles tentatives espacées ; sinon l’exécution échoue proprement et les résultats précédents restent servis |
| Contrôle de contrat | Colonne renommée, type changé (comme les identifiants des collisions d’octobre 2026) | Arrêt avant tout chargement, message précis |
| Fraîcheur | Source qui n’est plus mise à jour (comme les collisions de juin à octobre 2026) | L’exécution continue mais la source passe en état `STALE` et l’interface le dit |
| Nettoyage | Lignes invalides | Quarantaine avec raison ; si plus de X % sont rejetées (seuil réglable), l’exécution échoue |
| Kafka | Courtier indisponible | Le producteur réessaie ; aucun événement n’est perdu tant que le journal le conserve |
| Spark en flux | Arrêt brutal | Reprise depuis le point de reprise, sans doublon grâce à l’écriture idempotente |
| Chargement PostGIS | Échec en cours de route | Transaction annulée ; état précédent intact |

## 8. Rôle précis de chaque technologie

Aucune technologie imposée n’est retirée. Pour chacune : pourquoi, quel problème, où, quoi en entrée et en sortie, et pourquoi pas plus simple. Je dis franchement là où une solution plus simple existerait.

### 8.1 Java et Spring Boot

- **Pourquoi.** Les règles métier doivent être testables, versionnées et exposées par une API sécurisée. Spring Boot est le framework Java standard pour cela.
- **Problème résolu.** Transformer des comptages agrégés en décisions expliquées : indice de gravité, taux lissé avec intervalle, signaux convergents.
- **Où.** Modules `hotspots`, `cyclist-risk`, `complaints`, `zone-profile`, `platform`.
- **Entrée → sortie.** Faits lus dans PostGIS et paramètres de requête → JSON étiqueté (nature, intervalle, raisons, fraîcheur) et tuiles de carte.
- **Pourquoi pas plus simple.** Un script SQL ou Python calculerait les mêmes nombres. Spring apporte la sécurité, la validation, l’observabilité et des frontières de modules testables : c’est cela que le projet veut démontrer.

### 8.2 PostgreSQL et PostGIS

- **Pourquoi.** Un serveur transactionnel avec index spatiaux (GiST) et des fonctions géométriques (`ST_DWithin`, `ST_Intersects`, `ST_AsMVT`).
- **Problème résolu.** Répondre en quelques millisecondes à « quels accidents autour de ce point ? » ou « dans quel quartier est cette cellule ? », et fabriquer les tuiles de carte.
- **Où.** Couche de service, référentiels géographiques, résultats des analyses.
- **Entrée → sortie.** Faits chargés par Spark et référentiels → réponses spatiales à l’API et tuiles vectorielles.
- **Pourquoi pas plus simple.** Des fichiers GeoJSON ou SQLite avec SpatiaLite seraient plus simples, mais sans transactions concurrentes ni le serveur que l’industrie utilise.

### 8.3 Python et ETL

ETL signifie *Extraire, Transformer, Charger* : on récupère des données brutes, on les nettoie et on les met en forme, puis on les range à leur place. Dans CityPulse, les trois lettres ont chacune un propriétaire :

| Lettre | Qui | Quoi |
| --- | --- | --- |
| **E**xtraire | Python | Télécharger, contrôler le contrat, écrire `raw` |
| **T**ransformer | Spark + Sedona | Nettoyer, localiser, agréger |
| **C**harger | Chargeur idempotent | Écrire dans PostGIS |

La copie `raw` immuable rend la chaîne rejouable (une logique proche de l’ELT : on peut retransformer sans re-télécharger).

- **Pourquoi Python.** Riche en outils d’extraction (clients HTTP, Parquet, validation de schéma) et rapide à écrire. Il est imposé « si nécessaire » : il l’est ici pour l’extraction et le profilage.
- **Où et quoi.** Extracteurs par source : API paginée, ZIP de CSV mensuels, GeoJSON → fichiers `raw`, événements Kafka et rapport de contrôle.
- **Limite volontaire.** Aucune règle métier ni calcul lourd en Python : sinon la frontière de 5.7 s’effondre.

### 8.4 Apache Spark

- **Pourquoi.** Un moteur de calcul qui découpe un gros travail en morceaux exécutés en parallèle, avec **la même API pour les lots et pour les flux**.
- **Problème résolu.** Nettoyer et agréger des dizaines à centaines de millions de lignes (311, Citi Bike) sans les charger en mémoire, et réutiliser le code en flux.
- **Où.** Jobs `job-collisions`, `job-complaints311`, `job-bikeshare-exposure`, `job-reference-geo`.
- **Entrée → sortie.** `raw` en Parquet ou Kafka → `clean`, `curated`, faits chargés.
- **Pourquoi pas plus simple, et c’est discutable.** Pour les seuls accidents (2,31 millions de lignes), PostGIS ou DuckDB suffiraient. Même sur 311 et Citi Bike, DuckDB sur une machine ferait sans doute aussi bien. Spark se justifie ici par trois raisons : le volume potentiel, le code unifié lots et flux, et l’objectif d’apprentissage. Je le dis tel quel en entretien : c’est un choix assumé, pas une nécessité.

### 8.5 Apache Sedona

- **Pourquoi.** Sedona ajoute à Spark les types géométriques, les fonctions `ST_*`, des jointures spatiales optimisées et des statistiques spatiales déjà écrites : DBSCAN (regroupement par densité), Getis-Ord Gi\* (test de point chaud) et Local Outlier Factor (anomalies), disponibles en Java, Scala et Python.
- **Problème résolu.** Placer des dizaines de millions de points dans un quartier et une cellule ; dire quelles cellules sont des points chauds en comparant chacune à ses voisines.
- **Où.** Enrichissement spatial des trois sources ; statistiques du cas 1.
- **Entrée → sortie.** Coordonnées + polygones de quartiers → cellule H3 et quartier par ligne ; z-score et p-value de Gi\* ; groupes DBSCAN.
- **Pourquoi pas plus simple.** Spark seul ne comprend pas la géométrie. PostGIS ferait la jointure sur 2 millions d’accidents, mais pas de façon distribuée ni les statistiques de voisinage sur des centaines de millions de lignes.

### 8.6 Apache Kafka

- **Pourquoi.** Un journal d’événements durable, partitionné et rejouable.
- **Problème résolu, dit honnêtement.** Découpler producteurs et consommateurs, absorber les rafales, rejouer, isoler les messages invalides, et faire tourner le même code de transformation sur un flux sans le réécrire.
- **Où.** Chemins `replay` et `incremental_poll` des collisions et des plaintes 311, et seulement eux.
- **Entrée → sortie.** Événements JSON étiquetés → flux ordonné par clé, lu par Spark Structured Streaming.
- **Pourquoi pas plus simple.** Une tâche planifiée et des fichiers suffiraient pour livrer les mêmes résultats. Kafka n’est pas nécessaire fonctionnellement ; je ne crée aucune fonctionnalité artificielle pour le justifier, et je ne l’utilise pas pour Citi Bike. Version 4.x : mode KRaft seulement, sans ZooKeeper.

### 8.7 Visualisation

- **Choix.** Une petite application web TypeScript avec **MapLibre GL JS** (carte vectorielle open source). Les tuiles vectorielles sont produites par PostGIS (`ST_AsMVT`) via Spring Boot ; un panneau latéral affiche les explications, l’étiquette de nature et l’âge des données.
- **Pourquoi.** Afficher des centaines de milliers de cellules avec interaction ; l’interface ne contient aucune logique métier.
- **Pas de tableau de bord générique** (Superset, Metabase) : ce serait le « simple dashboard » que tu veux éviter ; les cartes Sedona/Kepler en notebook restent utiles pour explorer, pas comme produit.
- **Fond de carte.** Un fournisseur compatible OpenStreetMap, en respectant sa politique d’usage et son attribution, ou des tuiles auto-hébergées.

### 8.8 Docker et Docker Compose

**État implémenté :** le fichier racine `docker-compose.yml` lance PostGIS et Kafka, et définit les jobs à la demande (ingestion Python, PySpark + Sedona) ainsi que les migrations Flyway. Spark tourne en mode `local[*]` à l’intérieur de son conteneur de job ; il n’y a pas de cluster Spark. Le backend, la carte, le profil `cluster` et le profil `observability` ne sont **pas encore** conteneurisés. Mode d’emploi : section 14.

### 8.9 PostGIS ou Sedona ?

| Question | PostGIS | Sedona |
| --- | --- | --- |
| Nature | Base de données : stocke et répond | Moteur de calcul distribué sur Spark |
| Échelle | Une machine, quelques millions de lignes à l’aise | Plusieurs cœurs ou machines, centaines de millions de lignes |
| Délai de réponse | Millisecondes (index) | Secondes à minutes (un job) |
| Persistance et transactions | Oui | Non : lit et écrit des fichiers ou des tables |
| Rôle ici | **Servir** : « autour de », « dans », « les plus proches », tuiles | **Préparer** : jointures spatiales massives, statistiques spatiales |
| Exemple | Accidents à moins de 150 m d’un point cliqué | Placer des dizaines de millions de plaintes dans une cellule et un quartier |

Les deux parlent presque la même langue (`ST_Intersects`, `ST_Distance`…) : on apprend le vocabulaire une fois. **Sedona prépare, PostGIS sert.**

### 8.10 Spark et Kafka : complémentaires, pas concurrents

|  | Kafka | Spark |
| --- | --- | --- |
| Rôle | Transporter et conserver des événements | Calculer sur des données |
| Image | La voie ferrée et le registre des convois | L’usine qui transforme la marchandise |
| Sans l’autre | Transporte sans calculer | Calcule sans Kafka, en lisant des fichiers |
| Ensemble | Kafka délivre les événements dans l’ordre, de façon durable | Spark applique les mêmes transformations que pour l’historique |

### 8.11 Versions à figer au démarrage

| Brique | Cible | Remarque |
| --- | --- | --- |
| Java | 21 (LTS) | Compatible avec les versions visées ; à confirmer au premier build |
| Spring Boot | 4.1.x | La 3.5 est en fin de vie depuis le 30 juin 2026 ; la 4.2 est annoncée pour novembre 2026 : ne pas la prendre avant sa version finale |
| Spark + Sedona | Spark 4.0.x + `sedona-spark-shaded-4.0_2.13` 1.9.1 | Repli : Spark 3.5. Spark 4 n’existe qu’en Scala 2.13 |
| Kafka | 4.x (KRaft) | Pas de ZooKeeper |
| PostgreSQL + PostGIS | Versions courantes de l’image `postgis/postgis` | À fixer dans le fichier Compose |

Le couple Spark/Sedona est le point le plus fragile : on fixe les versions exactes, on les teste dans un job minimal dès la première semaine (voir 13), et on ne les met à jour que par une modification explicite.

## 9. Organisation des dossiers et des modules

### 9.1 Le dépôt

Un seul dépôt (monorepo) : les contrats de données, le code de calcul et le backend évoluent ensemble, et une seule commande lance tout.

```
citypulse/
├── docs/                    architecture (arc42 allégé), ADR, dictionnaire de données, runbooks
├── contracts/
│   ├── events/              schémas JSON des messages Kafka, versionnés
│   └── sources/             contrat attendu de chaque source : colonnes, types, fraîcheur maximale
├── infra/
│   ├── (docker-compose.yml est à la racine du dépôt ; voir section 14)
│   ├── postgres/            extensions, rôles
│   └── kafka/               création des topics
├── data-platform/
│   ├── ingestion/           Python
│   ├── spark/               Python (PySpark + Sedona), voir ADR 0004
│   └── notebooks/           profilage exploratoire, jamais déployé
├── backend/                 Spring Boot, Maven multi-modules
├── frontend/                TypeScript + MapLibre
└── Makefile                 make up, make backfill, make test…
```

**Qui possède le schéma de la base ?** Le backend, via les migrations Flyway. Les jobs Spark écrivent dans des tables dont le DDL est dans ces migrations ; un test de contrat vérifie que ce que Spark écrit correspond au schéma. Un seul propriétaire évite que deux outils fassent diverger la base.

### 9.2 Le backend Spring Boot

```
backend/
├── app/                  point d’entrée, assemblage, sécurité, configuration, migrations Flyway
├── shared-kernel/        CellId, Period, DataNature, Provenance, Interval : types de valeur seulement
├── platform/             fraîcheur des sources, exécutions de pipeline, modèle d’erreur de l’API
├── usecase-hotspots/
├── usecase-cyclist-risk/
├── usecase-complaints/
└── zone-profile/         vue combinée, sans règle de calcul propre
```

Chaque module de cas d’utilisation a la même forme (ici `usecase-cyclist-risk`) :

```
usecase-cyclist-risk/src/main/java/dev/citypulse/cyclistrisk/
├── domain/
│   ├── model/            CellExposure, RiskEstimate, ReliabilityStatus
│   ├── rule/             SmoothingPolicy, EligibilityRule, RelativeRisk
│   └── port/             interfaces de sortie : CellFactsPort, SourceFreshnessPort
├── application/          GetCyclistRiskRanking, GetCellRiskDetail : un cas d’utilisation par classe
├── api/                  implémente le contrat ZoneSignalProvider de platform (ex. CyclistRiskSignalProvider)
└── adapter/
    ├── in/web/           contrôleurs REST, DTO, conversions
    └── out/postgis/      implémentation des ports ; SQL dans resources/sql/*.sql
```

### 9.3 La plateforme de données

> **Note ADR-0004 (2026-12-02) :** Les modules ,  et tous les jobs (, , , ) sont écrits en **PySpark**, pas en Java/Maven. La structure de dossiers ci-dessous reste identique ; seul le langage change.

```
data-platform/ingestion/
├── pyproject.toml
├── src/citypulse_ingestion/
│   ├── core/             client HTTP, reprises, somme de contrôle, écriture raw, marqueur de progression
│   ├── contracts/        chargement et vérification des contrats de source
│   ├── sources/          collisions.py, complaints311.py, citibike.py, reference_geo.py
│   ├── publish/          producteur Kafka (replay, incremental)
│   └── cli.py            ingest backfill|replay|incremental --source …
└── tests/

data-platform/spark/
├── spark-common/         session Spark + Sedona, lecture/écriture, rapport d’exécution, quarantaine, chargeur PostGIS idempotent
├── transformations/      fonctions pures partagées par les lots et le flux : nettoyage, cellule H3, agrégation
├── job-reference-geo/    grille H3, quartiers, pistes cyclables
├── job-collisions/       nettoyage, faits, Gi*, DBSCAN
├── job-complaints311/    nettoyage, catégorisation, faits hebdomadaires
├── job-bikeshare-exposure/   activité Citi Bike par cellule
└── job-streaming/        lit Kafka et réutilise `transformations`
```

Le module `transformations` est le cœur de la promesse de 4.4 : lots et flux appellent les mêmes fonctions, donc la même règle de nettoyage ne peut pas exister en deux versions.

### 9.4 Frontières et règles de dépendance

| Paquet | Peut dépendre de | Ne peut pas dépendre de | Raison |
| --- | --- | --- | --- |
| `domain` | Java standard, `shared-kernel` | Spring, JDBC, `adapter`, `application` | Se teste sans framework ni base |
| `application` | `domain`, `shared-kernel`, ports de `platform` | `adapter` | Orchestre sans connaître la technique |
| `adapter.in.web` | `application`, `api` | Autres modules | Ne contient que du protocole HTTP |
| `adapter.out.postgis` | `domain.port`, JDBC | `adapter.in` | Détail technique remplaçable |
| `api` | `shared-kernel` | `domain` interne | Ce que les autres modules ont le droit de voir |
| `zone-profile` | `platform (contrat ZoneSignalProvider)` | `Tout module de cas d’utilisation` | Compose sans dupliquer les règles |

La construction **échoue** si ces règles sont violées, de deux façons : (1) les modules sont des modules Maven distincts, donc une dépendance interdite ne compile pas ; (2) des règles ArchUnit vérifient les dépendances à l’intérieur d’un module. Spring Modulith est une alternative possible, à évaluer pour votre version de Spring Boot avant adoption.

### 9.5 Choix de structure discutés

- **Accès à la base : JdbcClient et fichiers SQL, pas JPA.** Les requêtes sont analytiques et spatiales (`ST_DWithin`, jointures de géométries) ; un ORM les cacherait derrière des annotations. Le SQL lisible et testé avec Testcontainers vaut mieux ici. JPA resterait raisonnable pour des entités opérationnelles simples (exécutions de pipeline).
- **Maven multi-modules plutôt qu’un seul module avec des paquets.** Plus de fichiers `pom.xml`, mais une violation de frontière devient une erreur de compilation, plus forte qu’un test.
- **Un module `platform` séparé.** La fraîcheur des sources sert aux trois cas ; la mettre dans l’un d’eux créerait la dépendance que l’on cherche à interdire.

## 10. Fonctionnement détaillé de chaque cas d’utilisation

Chaque cas suit le même plan : pipeline Spark, règles Java, API et carte, contrôles de qualité, pièges. Tous les paramètres chiffrés sont des **valeurs de départ**, stockées en configuration et versionnées dans `method_version` ; on les ajuste après avoir regardé les vraies distributions.

### 10.1 Cas 1 — Accidents fréquents et points chauds (module `hotspots`)

**Pipeline Spark (`job-collisions`).**

1. **Contrat et fraîcheur.** Colonnes et types attendus ; date du dernier accident comparée à la date du jour (seuil de péremption propre à la source, réglable).
2. **Nettoyage.** Dédoublonnage sur l’identifiant de l’accident ; date et heure converties en heure de New York ; coordonnées manquantes ou (0, 0) ou hors de la ville : l’accident est **conservé et marqué non localisé** (jamais de position inventée) ; nombres de blessés et de tués vérifiés (non négatifs).
3. **Enrichissement (Sedona).** Cellule H3 de résolution 9 par accident ; quartier par jointure spatiale (les polygones, peu nombreux, sont diffusés à tous les travailleurs).
4. **Gravité par accident.** `FATAL` (au moins un tué), `INJURY` (au moins un blessé, aucun tué), `NO_INJURY`. Un drapeau `cyclist_hurt` si un cycliste est blessé ou tué (utile au cas 2).
5. **Faits.** Comptages par cellule et par mois et par gravité, plus une table séparée des accidents non localisés par borough et par mois.
6. **Statistiques spatiales (Sedona).** Gi\* appliqué à deux variables, le nombre d’accidents et le nombre d’accidents graves, sur les 36 derniers mois puis sur chaque année. Voisinage : les cellules à deux anneaux ou moins (environ 350 m). Résultat : un z-score et une p-value par cellule. DBSCAN sur les points (rayon d’environ 100 m, minimum d’environ 15 points ; distance sphéroïdique à vérifier dans la documentation de la version retenue) : sert à dessiner le **contour** d’un foyer, pas à le classer. Les deux méthodes se complètent : Gi\* dit *quelles cellules sont significatives*, DBSCAN dit *où le foyer commence et finit*.
7. **Rues et carrefours.** Noms de rues normalisés (majuscules, abréviations, espaces) ; clé de carrefour = paire de rues triée. Les noms sont saisis à la main par la police : les valeurs non reconnues sont rapportées, pas supprimées.
8. **Chargement idempotent** dans PostGIS.

**Règles métier Java.**

| Règle | Définition de départ |
| --- | --- |
| Indice de gravité | Tué × 10 + blessé × 3 + sans blessé × 1 : une **convention de travail** modifiable, pas une vérité |
| Part d’accidents graves | (blessés + tués) ÷ total |
| Significativité | Les p-values de Gi\* sont corrigées pour tests multiples (Benjamini-Hochberg, seuil 5 %) : sans cela, sur des milliers de cellules, des « points chauds » apparaîtraient par hasard |
| Tendance | 12 derniers mois comparés aux 12 précédents par un test de comparaison de deux comptages ; étiquette hausse, baisse ou stable ; « insuffisant » sous 10 accidents au total |
| Persistance | Point chaud significatif dans au moins 2 des 3 dernières années |
| Fiabilité | Avertissement si plus de 10 % des accidents du borough sont non localisés ; mois incomplets signalés (voir contrôles) |
| Classement | Points chauds significatifs triés par indice de gravité |
| Explication | Phrases générées à partir des règles déclenchées, par exemple : « 47 points de gravité sur 36 mois (rang 12 sur 3 400 cellules) ; significatif après correction ; tendance en hausse (8, 12, 15) ; 17 % d’accidents avec blessé » |

Les poids de gravité sont en Java et non dans Spark : changer la convention ne relance aucun job. **Test de robustesse prévu :** recalculer le classement avec d’autres poids et mesurer sa stabilité (corrélation de rang). Un classement qui bascule au moindre changement de poids ne doit pas être présenté comme certain.

**API (lecture seule).** `GET /api/v1/hotspots/cells` (fenêtre, borough, quartier) · `…/cells/{cellId}` (détail et explications) · `…/cells/{cellId}/timeseries` · `GET /api/v1/hotspots/streets` · `GET /api/v1/hotspots/tiles/{z}/{x}/{y}.mvt`.

**Carte.** Cellules colorées par indice de gravité (CALCULÉ) ; contour des points chauds significatifs ; contours DBSCAN en option ; liste des rues et carrefours ; légende avec étiquette de nature et date des données.

**Contrôles de qualité.** Total des faits + non localisés = lignes de `clean` ; **complétude mensuelle** : un mois dont le nombre d’accidents tombe sous la moitié de la médiane du même mois des trois années précédentes reçoit l’état `INCOMPLETE_MONTH` (c’est ce qui aurait détecté le trou de juin à octobre 2026) ; part de non localisés par mois.

**Pièges.** Les accidents sont ceux **déclarés à la police**. Le résultat dépend de la taille de cellule (on le teste en recalculant à d’autres résolutions). Un point chaud qui disparaît l’année suivante peut être un retour à la moyenne, pas une réussite d’aménagement.

### 10.2 Cas 2 — Taux de risque cycliste (module `cyclist-risk`)

**Numérateur (observé).** Accidents avec au moins un cycliste blessé ou tué, par cellule et par mois, produits par `job-collisions`. Limite : les accidents **sans** blessé ne sont pas comptés.

**Dénominateur (proxy).** `job-bikeshare-exposure`, étapes :

1. **Extraction** des fichiers mensuels (ZIP vers CSV vers Parquet), avec somme de contrôle.
2. **Contrat.** Schéma moderne attendu ; les anciens fichiers (avant 2021) sont refusés plutôt que mal interprétés.
3. **Nettoyage.** Heures converties en heure de New York (les changements d’heure créent des ambiguïtés : durée négative ou supérieure à 24 h rejetée) ; dédoublonnage sur l’identifiant de trajet ; trajets sans coordonnées de départ ou d’arrivée gardés pour l’autre extrémité ; stations hors de New York (par exemple Jersey City) exclues par polygone.
4. **Attribution.** Chaque départ et chaque arrivée est placé dans sa cellule. L’unité d’exposition est donc l’**extrémité de trajet** : un trajet compte deux fois (une à son départ, une à son arrivée). On l’écrit ainsi partout.
5. **Faits.** Départs et arrivées par cellule et par mois, plus le nombre de stations dans la cellule et ses voisines immédiates (pour décider de la couverture).
6. **Validation du proxy.** Pour chaque compteur du DOT, on compare, jour par jour, son comptage et l’activité Citi Bike de sa cellule (corrélation de rang et nombre de jours comparés). Le résultat est enregistré dans `ops` et affiché.

**Règles métier Java.**

| Règle | Définition de départ |
| --- | --- |
| Fenêtre | 36 mois, **mêmes mois** pour le numérateur et le dénominateur |
| Éligibilité | Au moins 5 000 extrémités sur la fenêtre (à calibrer sur la distribution observée), sinon `EXPOSITION_INSUFFISANTE` ; aucune station dans la cellule ni ses voisines : `HORS_COUVERTURE` |
| Taux brut | Accidents ÷ extrémités × 10 000 |
| Lissage | Modèle empirique bayésien gamma-Poisson : on tire les petits nombres vers le taux de référence du borough, d’autant plus fort que la cellule a peu d’exposition |
| Intervalle | 95 %, à partir de la loi gamma a posteriori |
| Risque relatif | Taux lissé ÷ taux de référence, avec son intervalle |
| Statuts | `ELEVE_FIABLE` si la borne basse du risque relatif dépasse 1 ; `ELEVE_INCERTAIN` si la moyenne est dans le décile supérieur mais la borne basse ne dépasse pas 1 ; `NORMAL` ; `FAIBLE` |
| Classement | Par **borne basse** du risque relatif, pas par la moyenne : une zone n’est classée haut que si les données le soutiennent |

**Exemple chiffré du lissage (valeurs fictives).** Référence : 2 accidents pour 10 000 extrémités ; force du lissage : l’équivalent de 20 000 extrémités. Zone Y : 5 accidents pour 5 000 extrémités, soit 10 pour 10 000 en brut. Taux lissé : (5 + 4) ÷ (5 000 + 20 000) = **3,6 pour 10 000** ; risque relatif 1,8 ; intervalle à 95 % d’environ 0,8 à 3,1. La borne basse est sous 1 : statut **`ELEVE_INCERTAIN`**. Le brut annonçait « cinq fois la normale » ; la prudence ramène à « peut-être deux fois, à confirmer ».

**Gestion des expositions manquantes ou estimées.** Trois états seulement : calculable, `EXPOSITION_INSUFFISANTE`, `HORS_COUVERTURE`. Pas d’imputation par défaut. Une extrapolation par voisinage serait possible plus tard ; elle serait marquée ESTIMÉ, désactivée par défaut et distinguée visuellement. Les accidents cyclistes tombant dans des cellules non évaluables sont **comptés à part** (« N accidents cyclistes hors zone évaluable ») : on ne les cache pas.

**Éviter de présenter une estimation comme une mesure.** Chaque réponse contient `nature = ESTIMATED`, `exposure_proxy = CITIBIKE_ENDPOINTS`, l’unité (« pour 10 000 extrémités de trajet Citi Bike »), l’intervalle, les effectifs et la qualité du proxy. L’interface atténue les cellules incertaines et grise les non évaluables.

**API.** `GET /api/v1/cyclist-risk/cells` (fenêtre, statut) · `…/cells/{cellId}` · `GET /api/v1/cyclist-risk/methodology` (paramètres et qualité du proxy) · `…/tiles/{z}/{x}/{y}.mvt`.

**Contrôles de qualité.** Alignement des mois entre numérateur et dénominateur ; part des accidents cyclistes hors zone évaluable ; stations qui apparaissent ou disparaissent (le réseau évolue) ; corrélation du proxy avec les compteurs.

**Tests.** Valeurs connues du lissage et de l’intervalle ; propriétés (à nombre égal d’accidents, plus d’exposition donne un taux plus faible ; le lissage rapproche toujours de la référence).

**Pièges.** Numérateur : tous les cyclistes ; dénominateur : seulement ceux de Citi Bike, dont la part varie selon les quartiers. La saisonnalité (été) joue sur les deux, d’où la fenêtre commune. Ce n’est donc **pas** une probabilité d’accident par trajet : c’est un indice de risque relatif entre zones, valable sous réserve du proxy.

### 10.3 Cas 3 — Plaintes 311 (module `complaints`)

**Pipeline Spark (`job-complaints311`).**

1. **Extraction.** Tout le 311 depuis 2020 (et 2010–2019 si l’on remonte plus loin) est écrit en `raw`, pas seulement les types d’infrastructure. Raison : le volume **total** de plaintes d’une cellule sert à estimer la propension locale à signaler (voir les règles). C’est aussi ce qui donne au calcul distribué un vrai travail sur ce cas.
2. **Profilage puis table de correspondance.** Une première passe compte les couples (type, détail) réellement présents. On construit à partir de ces valeurs observées une table `complaint_category_map` (versionnée) vers la taxonomie CityPulse : piste cyclable bloquée, nid-de-poule, chaussée endommagée, signalisation ou feu défaillant, défaut de trottoir ou de bordure, autre infrastructure. **Je ne fige pas ces correspondances de mémoire** : les libellés ont changé en décembre 2025 et varient selon l’agence.
3. **Contrat.** Colonnes attendues côté API (identifiant, dates d’ouverture et de clôture, agence, type, détail, statut, coordonnées) ; les noms d’API n’ont pas changé lors du renommage d’affichage, à confirmer dans le dictionnaire du portail.
4. **Nettoyage.** Dédoublonnage sur l’identifiant ; textes nettoyés ; clôture antérieure à l’ouverture rejetée (`INVALID_DURATION`) ; coordonnées validées comme pour les accidents (les plaintes sans position sont conservées et comptées à part).
5. **Catégorisation.** Jointure avec la table de correspondance ; les couples inconnus prennent la catégorie `UNMAPPED` et les plus fréquents sont listés à chaque exécution.
6. **Enrichissement.** Cellule H3 de résolution 9 et quartier ; **micro-cellule** de résolution 11 (environ 25 m de côté) pour distinguer un foyer concentré d’un phénomène diffus.
7. **Faits.** Par cellule, semaine et catégorie : plaintes ouvertes, encore ouvertes, délai de traitement médian et au 90e centile (sur les demandes clôturées), nombre de micro-cellules distinctes, nombre de couples (micro-cellule, jour) distincts. La catégorie `ALL_311` donne le volume total.
8. **Chargement idempotent.**

**Règles métier Java.**

| Règle | Définition de départ |
| --- | --- |
| Normale locale | Moyenne des 52 semaines précédentes pour la cellule et la catégorie, ramenée à la longueur de la fenêtre observée (14 jours) |
| Rapport à la normale | Observé ÷ attendu, avec un plancher sur l’attendu (0,5) pour éviter les divisions par presque zéro ; probabilité exacte d’une valeur au moins aussi grande sous loi de Poisson |
| **Pic** | Rapport ≥ 3, probabilité < 1 % et au moins 8 plaintes distinctes |
| **Chronique** | Au moins 3 plaintes par mois dans au moins 6 des 12 derniers mois |
| **Foyer ou diffus** | Foyer si au moins 60 % des plaintes tombent dans 3 micro-cellules ou moins ; sinon diffus |
| Plaintes distinctes | Nombre de couples (micro-cellule, jour) : compte prudent qui limite le poids des signalements répétés (les données ne contiennent pas d’identité du demandeur) |
| Propension à signaler | Volume `ALL_311` de la cellule comparé à la médiane de la ville ; au-dessus du 90e centile, avertissement « zone qui signale beaucoup », sans changer le signal |
| Délais | Médiane, 90e centile et part des demandes encore ouvertes depuis plus de 30 jours ; les demandes non clôturées ne sont **pas** ignorées (sinon la médiane paraît meilleure qu’elle n’est) |
| Liste d’inspection | Tri par type de signal (pic et foyer d’abord, puis chronique et foyer, puis pic diffus), puis par nombre de plaintes distinctes, puis par ancienneté de la plus vieille demande ouverte |

**API.** `GET /api/v1/complaints/signals` (catégorie, type de signal) · `…/cells/{cellId}/timeseries?category=` · `GET /api/v1/complaints/inspection-list` (borough, limite) · `GET /api/v1/complaints/categories` (taxonomie, version de la correspondance, valeurs non reconnues) · `…/tiles/{z}/{x}/{y}.mvt`.

**Carte.** Cellules colorées par rapport à la normale ; micro-cellules visibles en zoomant ; curseur de temps par semaine ; liste d’inspection RECOMMANDÉE à côté, avec raisons.

**Contrôles de qualité.** Part de `UNMAPPED` parmi les types d’infrastructure (l’exécution échoue au-delà d’un seuil, par exemple 5 %) ; part de plaintes sans position par mois ; continuité entre les deux jeux 2010–2019 et 2020–présent si on les réunit ; clôtures antérieures aux ouvertures.

**Tests.** Probabilité de Poisson contre des valeurs de référence ; jeu synthétique avec un pic planté dans une cellule et un bruit ailleurs (le pic doit sortir, rien d’autre) ; classement de la liste d’inspection sur des cas écrits à la main.

**Pièges.** Une plainte est un signalement, pas un constat. Les agences clôturent parfois sans trouver d’infraction ou sans résolution durable. La saisonnalité joue (neige, travaux). Un changement de règle de saisie fait bouger les séries sans changement sur le terrain, d’où le suivi de la version de correspondance.

### 10.4 La fiche zone (module `zone-profile`)

La fiche zone **n’est pas un quatrième cas d’utilisation** : c’est une vue qui rapproche les résultats des trois cas pour une cellule ou un quartier, afin de répondre à « pourquoi cette zone est-elle prioritaire ? ».

- **Comment.** Chaque cas implémente, dans son paquet `api`, un fournisseur de signaux (`HotspotSignalProvider`, `CyclistRiskSignalProvider`, `ComplaintSignalProvider`) défini par un contrat commun de `platform` (`ZoneSignalProvider`). Chaque signal a un code, une phrase, une étiquette de nature, ses chiffres de preuve et la date de ses données. `zone-profile` ne connaît aucun cas : il reçoit la liste des fournisseurs par injection.
- **Règle de convergence.** On compte **le nombre de cas d’utilisation qui déclenchent au moins un signal** (de 0 à 3), pas le nombre de signaux. Deux signaux du même cas (par exemple « point chaud significatif » et « persistant ») ne pèsent donc pas double.
- **Niveaux.** Trois cas qui convergent : niveau A (examiner en premier). Deux : niveau B. Un : niveau C (à surveiller). Étiquette **RECOMMANDÉ**, avec les raisons listées par cas.
- **Absence de donnée ≠ absence de signal.** Un cas non évaluable (hors couverture, exposition insuffisante, mois incomplet) s’affiche « non évaluable », jamais « aucun signal ».
- **Ce qu’elle ne fait pas.** Aucun score pondéré, aucune prédiction, aucune règle de calcul propre. Si une règle manque, elle va dans le module concerné.

## 11. Stratégie d’extensibilité

### 11.1 Ce qui rend l’ajout possible : des mécanismes, pas une promesse

| Mécanisme | Où il vit | Effet |
| --- | --- | --- |
| Contrat de source (un fichier par source) et extracteur dédié | `contracts/sources/`, `ingestion/sources/` | Une nouvelle source = un contrat et un extracteur, sans toucher aux autres |
| Gabarit de module identique pour chaque cas | `usecase-*` (domain, application, api, adapter) | Un nouveau cas = une copie du gabarit, avec les mêmes règles de dépendance |
| Schéma PostgreSQL par cas, migrations préfixées | `backend/app` (Flyway) | Aucune collision de tables ni de migrations |
| Jobs Spark en modules Maven qui réutilisent `spark-common` et `transformations` | `data-platform/spark/` | Un nouveau job réutilise l’existant ; on **ajoute** des transformations plutôt que d’en modifier |
| Contrat `ZoneSignalProvider` défini dans `platform` | `platform`, implémenté dans l’`api` de chaque cas | La fiche zone intègre un nouveau cas **sans que `zone-profile` change** : elle reçoit la liste des fournisseurs par injection |
| Préfixe d’API et tuiles par cas, registre de couches côté carte | Contrôleurs, frontend | Les nouvelles routes et couches s’ajoutent sans toucher les anciennes |
| Dépendances interdites vérifiées à la construction | Modules Maven, ArchUnit | Un nouveau module ne peut pas, par accident, dépendre d’un cas existant |

### 11.2 Exemple concret : ajouter un quatrième cas dans quelques mois

Prenons un cas **hypothétique**, uniquement pour illustrer la marche à suivre (je ne le développe pas) : « évaluer ce qui change dans une zone avant et après un aménagement ».

1. **Cadrer** le besoin avec les sept points de la section 2, dans `docs/usecases/` ; écrire un ADR.
2. **Contrats.** Ajouter le contrat de chaque nouvelle source (`contracts/sources/…`) et, si besoin, un schéma d’événement.
3. **Extracteur.** Ajouter le module Python de la source et l’enregistrer dans la ligne de commande.
4. **Job Spark.** Créer `job-<nom>` qui utilise `spark-common` et les transformations existantes ; ajouter les transformations nouvelles dans `transformations`, sans modifier celles que les autres jobs utilisent.
5. **Base.** Créer le schéma `<nom>` par une migration Flyway préfixée.
6. **Module backend.** Copier le gabarit `usecase-<nom>`, écrire d’abord les tests du domaine, puis les règles.
7. **Signaux.** Si le cas produit des signaux de priorité, implémenter `ZoneSignalProvider` dans son `api`.
8. **Assemblage.** Ajouter la dépendance Maven dans `app` et la configuration : c’est la seule modification de l’existant.
9. **Carte.** Ajouter une couche de tuiles et une entrée dans le registre de couches du frontend.
10. **Vérifier.** Les tests d’architecture et la CI par module s’appliquent déjà ; les trois premiers cas passent sans modification.

### 11.3 Limites et couplages qui restent, dits franchement

- **La grille H3 est partagée** : changer sa résolution touche tous les cas. D’où `grid_version` dans chaque fait et la possibilité de recalculer par version.
- **Les référentiels `ref` sont communs** (quartiers, grille, pistes) : c’est voulu, et ils sont en lecture seule pour les modules.
- **`transformations` est un point de partage.** Modifier une fonction existante impose de relancer les tests de tous les jobs qui l’utilisent ; la règle « ajouter, ne pas modifier » limite le risque.
- **Les niveaux A, B, C de la fiche zone** supposent trois cas. Avec quatre, il faut décider ce que signifie « convergence » (par exemple trois cas sur quatre) : c’est une décision métier, portée par la configuration, pas par le code.

## 12. Qualité, tests, sécurité et déploiement

### 12.1 Qualité des données : trois niveaux de contrôle

| Niveau | Contrôle | Réaction |
| --- | --- | --- |
| Contrat (source entière) | Colonnes, types, fraîcheur, volume plausible | Arrêt avant tout chargement, ou état `STALE` pour la fraîcheur |
| Ligne | Coordonnées valides, dates cohérentes, doublons, catégorie connue | Quarantaine avec motif ; arrêt si le taux de rejet dépasse un seuil |
| Agrégat | Total des faits = total des lignes valides ; complétude mensuelle ; part de non localisés | Alerte et état `INCOMPLETE_MONTH`, répercutés dans l’API et sur la carte |

Le rapport de chaque exécution liste les lignes lues, valides, rejetées **par motif**, et les valeurs non reconnues les plus fréquentes.

### 12.2 Traçabilité

Chaque exécution écrit une ligne dans `ops.pipeline_run` : identifiant d’exécution, job, version du code (hachage Git), versions de Java, Spark et Sedona, empreinte des paramètres (`method_version`), identifiants des instantanés de source (somme de contrôle, date de récupération, date du dernier événement), lignes lues, valides et rejetées, durée, statut. **Toute réponse d’API cite le `run_id`** qui l’a produite : on peut toujours répondre à « d’où vient ce chiffre ? ».

### 12.3 Reproductibilité

- Versions figées partout (Maven, dépendances Python verrouillées, images Docker avec versions précises, jamais `latest`).
- Copies `raw` immuables : elles sont l’ancre, car les API publiques changent avec le temps.
- Sorties déterministes : tri explicite, pas d’horodatage dans les faits, graines fixées.
- Une commande `make reproduce RUN=<id>` reconstruit les faits depuis les instantanés et compare leurs empreintes avec celles d’origine.
- Paramètres et méthode versionnés : changer un poids crée une nouvelle `method_version`, l’ancienne reste consultable.

### 12.4 Tests

La répartition par partie est en 5.9. Compléments :

- **Jeux d’exemple.** Un mois et quelques milliers de lignes par source, avec une réponse attendue connue (« golden tests »). Pour Citi Bike, des données **synthétiques** : la licence interdit de republier les fichiers réels.
- **Tests de propriétés.** Par exemple : somme des faits par cellule + non localisés = total ; relancer un chargement ne change rien.
- **Test de rejeu.** Rejouer deux fois le même flux Kafka donne exactement les mêmes faits.
- **Test de bout en bout.** `docker compose up` avec le jeu d’exemple, puis appel de l’API et vérification de la carte de tuiles.
- **Sensibilité.** Les analyses de robustesse annoncées en 10.1 sont des tests automatisés, pas des promesses.

### 12.5 Sécurité de l’API

| Mesure | Détail |
| --- | --- |
| Authentification | Spring Security en serveur de ressources avec jetons JWT (émetteur, audience et expiration vérifiés). En développement : jetons de test ou Keycloak en profil optionnel ; en production : un fournisseur d’identité externe |
| Autorisation | Rôles `VIEWER` (lecture), `ANALYST` (paramètres de méthode en lecture), `OPERATOR` (état des pipelines, `/ops`) |
| Données ouvertes, API protégée | Les données sont publiques, mais l’API est authentifiée pour tracer et limiter les abus, et pour montrer une pratique réaliste |
| Entrées | Validation (bornes de fenêtres et de pagination, listes de valeurs autorisées), requêtes SQL paramétrées, jamais concaténées |
| Exposition | CORS restrictif, en-têtes de sécurité, limitation de débit (optionnelle), Actuator protégé |
| Secrets | Variables d’environnement ou secrets Docker, jamais dans Git |
| Chaîne de production | Analyse des dépendances (OWASP Dependency-Check ou Dependabot), images exécutées sans droits administrateur, journaux sans données sensibles |

### 12.6 Déploiement avec Docker Compose

Services réellement définis dans `docker-compose.yml` (détails et commandes : section 14) :

| Service | Rôle | Profil |
| --- | --- | --- |
| `postgis` | Base de service (PostGIS 17 + h3-pg), volume `pgdata` | défaut |
| `kafka` | Journal d’événements (mode KRaft), volume `kafkadata` | défaut |
| `migrate` | Flyway, applique `backend/app/src/main/resources/db/migration` | `tools` |
| `ingestion` | Job Python à la demande : téléchargement → lac `raw` + `ops.source_snapshot` | `jobs` |
| `spark` | Job PySpark + Sedona à la demande (`local[*]`) : lac → lac / PostGIS | `jobs` |
| `ingestion-dev`, `spark-dev` | Mêmes images + pytest/ruff + tests | `dev` |

Pas encore implémentés (cible de conception) : `backend` et `frontend` en conteneur, initialisation des topics Kafka, profils `cluster` (Spark maître/travailleur) et `observability` (Prometheus, Grafana), limites de mémoire.

### 12.7 Suivi des performances et de la qualité

- **Pipelines.** Durée par étape, lignes par seconde, taux de rejet, déséquilibre des partitions (Spark UI et journaux d’événements), retard de lecture Kafka.
- **API.** Latence au 95e centile par route et taux d’erreur (Micrometer, exposés par Actuator).
- **PostGIS.** `EXPLAIN ANALYZE` des requêtes clés, vérifiées par un test de régression.
- **Budgets de départ (cibles à mesurer, pas des mesures)** : réponse d’API sous 300 ms au 95e centile et tuile sous 150 ms sur le jeu de données de développement ; à réviser après mesure.

---

## 13. Base de données PostGIS — Guide d’exploitation

### 13.1 Démarrer la base

```bash
# Construire l’image personnalisée (PostGIS 17-3.5 + h3-pg) puis démarrer
docker compose build postgis
docker compose up -d postgis

# Vérifier que la base est prête
docker compose ps
docker exec citypulse-postgis pg_isready -U citypulse -d citypulse
```

Flyway exécute automatiquement les migrations V1–V7 au démarrage du backend Spring Boot.
Pour les lancer sans backend et sans Java sur l’hôte (conteneur `flyway/flyway`, mêmes fichiers SQL,
utilisateur `POSTGRES_USER` du `.env`, qui doit être le superutilisateur ayant initialisé le volume) :

```bash
cd data-platform && make migrate
```

Alternative avec Maven sur l’hôte (développement du backend) :

```bash
cd backend/app
./mvnw flyway:migrate -Dflyway.url=jdbc:postgresql://localhost:5433/citypulse \
    -Dflyway.user=citypulse -Dflyway.password=<mot-de-passe>
```

### 13.2 Créer les utilisateurs de connexion

Les migrations créent des **rôles de groupe** NOLOGIN (`citypulse_writer`, `citypulse_reader`).
Les utilisateurs de connexion sont créés **hors migrations**, par exemple :

```sql
-- À exécuter en tant que citypulse (superuser) après les migrations
CREATE USER spark_writer  PASSWORD 'changeme' IN ROLE citypulse_writer;
CREATE USER api_reader    PASSWORD 'changeme' IN ROLE citypulse_reader;
```

Ajoutez ces commandes à votre script d’initialisation Docker ou à votre gestionnaire de secrets.

### 13.3 Chaînes de connexion

| Composant | Rôle | Chaîne JDBC |
|-----------|------|-------------|
| Spark (écriture staging + publish) | `citypulse_writer` | `jdbc:postgresql://localhost:5433/citypulse?user=spark_writer&password=…` |
| Spring Boot backend (lecture seule) | `citypulse_reader` | `jdbc:postgresql://localhost:5433/citypulse?user=api_reader&password=…` |
| Flyway (DDL, migrations) | `citypulse` (superuser) | `jdbc:postgresql://localhost:5433/citypulse?user=citypulse&password=…` |

Dans `docker-compose.yml`, le port est `5433:5432` (hôte:conteneur). Les chaînes ci-dessus sont celles des outils lancés **sur l’hôte**. Les conteneurs de jobs (`ingestion`, `spark`) passent par le réseau Compose : `postgis:5432`, soit `jdbc:postgresql://postgis:5432/citypulse` (Compose leur fournit `PGHOST=postgis` et `PGPORT=5432`).
En production, remplacez `localhost:5433` par l’adresse du serveur.

Variables d’environnement du backend (fichier `.env` ou secrets) :

```
DB_URL=jdbc:postgresql://localhost:5433/citypulse
DB_USERNAME=api_reader
DB_PASSWORD=<mot-de-passe-reader>
```

### 13.4 Structure des schémas

| Schéma | Propriétaire des données | Accès |
|--------|--------------------------|-------|
| `ref` | Spark (`reference_geo`) | lecture : writer + reader |
| `ops` | Spark (tous les jobs) | lecture : writer + reader ; écriture directe : writer (sauf `published_run`) |
| `hotspots` | Spark (`collisions`, `gistar`, `cluster`) via `ops.publish()` | lecture : writer + reader |
| `staging` | Spark (écriture JDBC) | écriture + lecture : writer seulement |

### 13.5 Protocole de publication (Spark → PostGIS)

```
1. INSERT ops.source_snapshot         (ou réutiliser via UNIQUE(source, checksum))
2. INSERT ops.pipeline_run            status='RUNNING'
3. df.write.jdbc → staging.<table>   (une ou plusieurs tables, avec run_id)
4. UPDATE ops.pipeline_run            SET rows_read, rows_valid, rows_rejected
   INSERT ops.pipeline_rejection      (motifs détaillés)
5. SELECT ops.publish(:run_id, ARRAY['hotspots.cell_month_fact', …])
   -- En cas d’erreur :
   UPDATE ops.pipeline_run SET status='FAILED', finished_at=now(), error_message=…
```

`ops.publish()` valide, publie atomiquement et passe le run à `SUCCESS` en une seule transaction.
Les lecteurs voient les anciennes données jusqu’au commit (READ COMMITTED, MVCC).

### 13.6 Lancer les tests d’intégration

Les tests `DatabaseMigrationTest` utilisent Testcontainers : ils construisent l’image
`postgis/postgis:17-3.5 + postgresql-17-h3` au premier lancement, puis la mettent en cache.
Docker doit être en cours d’exécution.

```bash
cd backend/app
./mvnw test -Dtest=DatabaseMigrationTest
```

Les tests vérifient :
- Toutes les migrations s’appliquent sans erreur.
- Les contraintes CHECK rejettent les mauvaises données (comptages négatifs, `cell_id` en majuscules, `p_value` = 1,5, mois non au premier du mois).
- `ops.publish()` est atomique : un échec de contrainte annule l’ensemble de la publication.
- Le rôle `citypulse_reader` ne peut pas écrire dans les tables `hotspots`.

### 13.7 Déviations par rapport au contrat (hotspots-v0 → v1)

| # | Déviation | Raison |
|---|-----------|--------|
| 1 | `window` → `time_window` dans `cell_gistar` et `cluster` | `WINDOW` est un mot réservé SQL ; toute requête nécessiterait des guillemets |
| 2 | `cell_id` en minuscules (`^[0-9a-f]{15}$`) | h3-java (`h3ToString`) et h3-pg émettent des minuscules ; les comparaisons doivent correspondre |
| 3 | `staging.*` + `ops.publish()` | Le writer JDBC de Spark valide par partition ; DELETE+INSERT dans une transaction ne peut pas venir de `df.write.jdbc` |
| 4 | `ops.published_run` | Le backend doit savoir quel run est actif pour chaque table |
| 5 | `ops.pipeline_rejection` | Décompte des rejets par motif, pas seulement un total |
| 6 | `ops.pipeline_run` : `grid_version`, `h3_resolution`, `error_message` ajoutés | Traçabilité de la grille sans répéter la version sur chaque ligne de faits |
| 7 | Signature de `ops.publish` : `(UUID, TEXT[])` | Prend toutes les tables d’un run en un seul appel ; le run passe à `SUCCESS` exactement une fois |

---

## 14. Exécution dockerisée (état implémenté)

### 14.1 Principe

Toute charge de travail du pipeline tourne **dans un conteneur**. L’hôte (Fedora) n’a besoin que de **Docker, Docker Compose et `make`** : ni Python, ni Java, ni PySpark, ni uv ne sont nécessaires sur l’hôte pour exécuter le pipeline.

- Les jobs Spark sont écrits en **Python avec PySpark** (ADR 0004). Aucun job n’est écrit en Java ou en Scala.
- L’image Spark contient un **JRE Java 17 uniquement parce que Spark a besoin d’une JVM** pour s’exécuter. Il ne sert pas à écrire des jobs.
- Spark tourne en mode **`local[*]`** dans le conteneur `spark` (configuration inchangée de `common/session.py`). Ce n’est pas un cluster distribué.

Flux par lots implémenté :

```
Source (NYC Open Data) → conteneur ingestion → lac partagé (/lake) → conteneur spark (PySpark + Sedona) → PostGIS
                              └──────────── ops.source_snapshot / ops.pipeline_run ────────────┘
```

Kafka tourne dans Compose, mais aucun job actuel ne l’utilise : le flux par lots ne passe pas par Kafka.

### 14.2 Services Compose

| Service | Image | Profil | Responsabilité |
| --- | --- | --- | --- |
| `postgis` | `citypulse/postgis-h3:17-3.5` (`infra/postgres/Dockerfile`) | défaut | Base PostGIS + h3, volume `pgdata`, contrôle de santé `pg_isready`, publié sur l’hôte en `5433` |
| `kafka` | `apache/kafka:4.4.0` | défaut | Broker KRaft, volume `kafkadata` ; interne `kafka:9092`, hôte `localhost:9094` |
| `migrate` | `flyway/flyway:12.4.0-alpine` | `tools` | Applique les migrations du backend (montées en lecture seule) |
| `ingestion` | `citypulse/ingestion:latest` (`data-platform/ingestion/Dockerfile`, cible `runtime`) | `jobs` | `python -m citypulse_ingestion.ingest …` |
| `spark` | `citypulse/spark:latest` (`data-platform/spark/Dockerfile`, cible `runtime`) | `jobs` | `python -m citypulse_spark.jobs.…` avec Sedona, GeoTools et le JDBC PostgreSQL |
| `ingestion-dev`, `spark-dev` | mêmes Dockerfiles, cible `dev` | `dev` | Ajoutent l’extra `dev` (pytest, ruff…) et le dossier `tests/` |

Les services des profils `jobs`, `dev` et `tools` ne démarrent jamais avec `make up`. Ils sont lancés comme conteneurs éphémères (`docker compose run --rm`), qui attendent que `postgis` soit sain. Tous partagent le réseau Compose par défaut et se joignent par nom de service (`postgis`, `kafka`).

### 14.3 Images

- **Python 3.11** (`python:3.11.11-slim-bookworm`), dépendances installées par `uv sync --frozen` depuis le `uv.lock` existant de chaque composant : aucune dépendance n’est redéclarée dans un Dockerfile. Le projet est installé **non éditable** dans `/app/.venv`, qui est placé dans le `PATH`. L’entrypoint est `python -m`, la commande est le module à lancer.
- **Image Spark :** `openjdk-17-jre-headless` (avec un `JAVA_HOME` qui suit l’architecture de build), plus les JAR téléchargés au build dans `/app/jars` :
  `sedona-spark-shaded-4.0_2.13-1.9.1.jar`, `geotools-wrapper-1.9.1-33.5.jar` et `postgresql-42.7.4.jar`. Ces versions correspondent à PySpark 4.0.5, Scala 2.13 et Sedona 1.9.1. `session.py` les lit dans `/app/jars` (valeur par défaut de `SEDONA_JARS_DIR`).
- Les conteneurs tournent en **utilisateur non-root, uid 1000** (`spark` et `ingest`). Le code est en lecture seule ; seuls `/lake` et `/tmp` sont écrits.
- Le `.env` n’est jamais copié dans une image. Les `.dockerignore` excluent `.venv` et les caches.

### 14.4 Lac de données partagé

Le dossier de l’hôte `data-platform/lake/` (ignoré par Git) est monté par **bind mount** sur **`/lake`** dans `ingestion`, `ingestion-dev`, `spark` et `spark-dev`, avec `CITYPULSE_LAKE_ROOT=/lake`. Il n’existe qu’une seule copie : ce que l’ingestion écrit dans `/lake/raw/...` est immédiatement visible par Spark, qui écrit dans `/lake/clean/...`. L’arborescence (`raw/`, `clean/`, `curated/`) et les formats sont inchangés.

L’option `:z` relabellise le dossier pour SELinux (Fedora en mode *Enforcing*). Les fichiers créés appartiennent à l’uid 1000, qui est l’utilisateur habituel de l’hôte.

### 14.5 Configuration (`.env`)

Compose lit le `.env` **à la racine du dépôt** (modèle : `.env.example`) et ne transmet aux jobs que les variables dont ils ont besoin :

| Variable | Dans les conteneurs de jobs |
| --- | --- |
| `PGHOST` | **forcée à `postgis`** (nom du service) |
| `PGPORT` | **forcée à `5432`** (port interne, pas le port publié `5433`) |
| `PGDATABASE`, `PGUSER`, `PGPASSWORD` | reprises du `.env` |
| `CITYPULSE_LAKE_ROOT` | `/lake` |

`PGHOST=localhost` et `PGPORT=5433` restent dans `.env` pour les outils lancés sur l’hôte (psql, DBeaver, backend). `POSTGRES_DB`, `POSTGRES_USER` et `POSTGRES_PASSWORD` désignent le superutilisateur créé **à la première initialisation** du volume `pgdata`. Ce compte sert aussi à `make migrate`. Changer ces valeurs après coup ne modifie pas une base déjà initialisée.

### 14.6 Commandes

Toutes les cibles sont dans `data-platform/Makefile` et appellent `docker compose -f ../docker-compose.yml`. Les cibles de jobs ajoutent `--build`, pour que le code modifié soit reconstruit (cache Docker) avant l’exécution.

```bash
cd data-platform

make build                 # construit toutes les images (jobs + dev + postgis)
make up                    # démarre postgis et kafka, attend qu'ils soient sains
make ps                    # état des services
make logs                  # journaux (Ctrl-C pour quitter)
make migrate               # migrations Flyway (base neuve)
make down                  # arrête les services (les volumes sont conservés)

# Ingestion (conteneur ingestion)
make ingest-collisions     # CSV en masse → /lake/raw/collisions/<date>/ + ops.source_snapshot
make ingest-collisions-soda
make ingest-nta

# PySpark (conteneur spark) — RAW_PATH est un chemin *conteneur*
make clean SNAPSHOT_ID=<uuid> RAW_PATH=/lake/raw/collisions/2026-12-01
make smoke                 # Sedona + H3 sur 10 points codés en dur, n'écrit rien
make db-smoke              # aller-retour JDBC + ops.publish (écrit puis nettoie des lignes de test)

# Qualité (conteneurs *-dev)
make test                  # tests Spark hors DB/Sedona + tests ingestion
make test-sedona           # tests nécessitant les JAR Sedona
make test-db               # tests d'intégration DB (lance db_smoke)
make lint                  # ruff
make notebook              # JupyterLab (spark-dev) sur http://127.0.0.1:8888, notebooks montés sur /notebooks
```

`make install` (et `install-spark`, `install-ingestion`) construit désormais les images au lieu de lancer `uv sync` sur l’hôte. Commande ponctuelle quelconque (depuis la racine du dépôt) :

```bash
docker compose run --rm spark citypulse_spark.jobs.<module> [args]
docker compose run --rm ingestion citypulse_ingestion.ingest --help
```

Créer l’utilisateur de connexion des jobs (une fois, après `make migrate`, voir 13.2) :

```bash
docker exec -it citypulse-postgis psql -U <POSTGRES_USER> -d citypulse \
  -c "CREATE USER spark_writer PASSWORD '<PGPASSWORD>' IN ROLE citypulse_writer;"
```

### 14.7 Dépannage

| Symptôme | Cause probable / remède |
| --- | --- |
| `could not translate host name "postgis"` | Le job n’est pas sur le réseau Compose : lancez-le avec `docker compose run` ou `make`, pas avec `docker run`. |
| `connection refused … localhost:5433` dans un job | `PGHOST`/`PGPORT` sont forcés dans Compose ; vérifiez avec `docker compose run --rm --entrypoint env spark`. |
| `password authentication failed` | `PGUSER`/`PGPASSWORD` du `.env` ne correspondent pas à un rôle de connexion existant (voir 13.2). |
| `make migrate` : `permission denied for table flyway_schema_history` | `POSTGRES_USER` dans `.env` n’est pas le superutilisateur qui a initialisé `pgdata` (et qui possède la table). Remettez ses identifiants. |
| `Permission denied` sur `/lake` | SELinux (le montage a besoin de `:z`, déjà présent) ou un hôte dont l’uid n’est pas 1000 : `sudo chown -R 1000:1000 data-platform/lake`. |
| `ClassNotFoundException` Sedona ou `org.postgresql.Driver` | L’image n’a pas les JAR : `make build`, puis `docker compose run --rm --entrypoint ls spark /app/jars`. |
| Le job exécute un code ancien | Les cibles `make` reconstruisent ; avec `docker compose run` directement, ajoutez `--build`. |
| Spark manque de mémoire | `spark.driver.memory` vaut 4g (session) ; augmentez la mémoire allouée à Docker. |

### 14.8 Limites connues

- `ops.pipeline_run.git_sha` vaut `unknown` pour les runs lancés en conteneur : `common/run.py` appelle `git rev-parse`, et l’image ne contient ni git ni le dépôt.
- Le backend Spring Boot et le frontend ne sont pas encore conteneurisés (le backend se lance toujours avec `./mvnw` sur l’hôte).

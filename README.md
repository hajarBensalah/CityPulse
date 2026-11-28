backend : ton application Java Spring Boot.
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
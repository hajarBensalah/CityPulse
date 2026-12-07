/**
 * Every user-facing French text of the hotspots UI, in one place: labels,
 * danger-level wording, sentence templates and the contributing-factor
 * translations. UI modules import from here; they hold no free-text strings.
 */

export const fr = {
  app: {
    loading: 'Chargement…',
  },

  controls: {
    window: 'Période',
    variable: 'Type d’accident',
  },

  about: {
    dataAsOf: 'Données au',
    button: 'À propos des données',
    title: 'À propos des données',
    source: 'Source',
    grid: 'Grille',
    nature: 'Nature',
    method: 'Méthode',
    run: 'Run',
    published: 'Publié',
    observed: 'OBSERVÉ',
    noProvenance: 'aucune provenance',
    ageTitle: 'Âge des données',
    ageUnknown: 'âge inconnu',
  },

  /** Wording of the four danger levels (see domain/niveau.ts). */
  levels: {
    tres_dangereuse: {
      label: 'Zone très dangereuse',
      phrase:
        'Il y a nettement plus d’accidents ici que dans les rues voisines, et ce n’est pas dû au hasard.',
    },
    a_risque: {
      label: 'Zone à risque',
      phrase:
        'Il y a nettement plus d’accidents ici que dans les rues voisines, et ce n’est pas dû au hasard.',
    },
    normale: {
      label: 'Situation normale',
      phrase: 'Le nombre d’accidents ici est comparable à celui des rues voisines.',
    },
    plus_sure: {
      label: 'Plus sûre que les alentours',
      phrase: 'Il y a nettement moins d’accidents ici que dans les rues voisines.',
    },
  },

  ranking: {
    title: 'Classement',
    onlyDangerous: 'Afficher seulement les zones dangereuses',
    countAtRisk: (n: number) => `${n} zone${n > 1 ? 's' : ''} à risque à NYC`,
    empty: 'Aucune zone à afficher.',
    prev: '‹ Préc.',
    next: 'Suiv. ›',
    unknownPlace: 'Lieu en cours de chargement…',
    placeUnavailable: 'Lieu indisponible',
  },

  place: {
    outsideNeighbourhood: 'Hors quartier',
  },

  counts: {
    crashes: (n: number) => `${n} accident${n > 1 ? 's' : ''}`,
    deaths: (n: number) => `${n} mort${n > 1 ? 's' : ''}`,
  },

  map: {
    legendTitle: 'Niveau de danger',
    cluster: 'Groupe de zones dangereuses',
    crashesTitle: 'Accidents (zone sélectionnée)',
    clusterZones: (n: number) => `${n} zones voisines`,
    popup: {
      date: 'Date',
      place: 'Lieu',
      victims: 'Victimes',
      cause: 'Cause',
      vehicle: 'Véhicule',
    },
  },

  panel: {
    close: 'Fermer',
    loadingTitle: 'Zone',
    notAnalysedTitle: 'Zone non analysée',
    notAnalysed:
      'Cette zone n’a pas été évaluée pour cette période et ce type d’accident (aucun accident ou zone hors quartier).',
    noCrashTitle: 'Aucun accident localisé',
    noCrash:
      'Aucun accident géolocalisé dans cette zone pour la période choisie. Les accidents sans coordonnées valides ne sont pas affichés.',
    keyFigures: 'Chiffres clés',
    crashes: 'accidents',
    injured: 'blessés',
    killed: 'tués',
    whoIsHit: 'Voir qui est touché',
    cyclists: 'cyclistes blessés',
    pedestrians: 'piétons blessés',
    motorcyclists: 'motards blessés',
    severityTitle: 'Gravité des accidents',
    pointsShown: (n: number) => `Afficher sur la carte (${n}) :`,
    all: 'Tous',
    comparison: (pct: number) => `Plus accidentée que ${pct} % des zones de NYC`,
    peakTitle: (range: string) => `Pic d’accidents : ${range}`,
    hourRange: (from: number, to: number) => `${from} h – ${to} h`,
    hourTick: (h: number) => `${h} h`,
    hourBar: (h: number, v: number) => `${h} h : ${v} accident${v > 1 ? 's' : ''}`,
    hoursAria: 'Accidents par heure de la journée',
    dayTitle: (day: string) => `Jour le plus risqué : ${day}`,
    daysAria: 'Accidents par jour de la semaine',
    trendTitle: (label: string) => `Tendance : ${label}`,
    trendCaption: (variable: string) => `Par mois · ${variable.toLowerCase()}`,
    noRange: 'Période indisponible pour ce choix.',
    causesTitle: 'Causes les plus fréquentes',
    causeShare: (pct: number) => `${pct} % des accidents`,
    streetsTitle: 'Rues principales',
    techTitle: 'Détails techniques',
    clusterTitle: 'Groupe de zones dangereuses',
    clusterText:
      'Un groupe réunit des zones dangereuses qui se touchent : le danger s’étend sur plusieurs rues.',
    zones: 'Zones',
    period: 'Période',
    variable: 'Type d’accident',
    clusterId: 'Identifiant du groupe',
  },

  chart: {
    monthlyAria: (variable: string) => `Nombre par mois — ${variable}`,
    noMonthly: 'Aucune donnée mensuelle',
    max: (n: number) => `max ${n}`,
  },

  /** Trend of the monthly series (domain/resume.ts → trend()). */
  trend: {
    hausse: 'En hausse',
    baisse: 'En baisse',
    stable: 'Stable',
    insuffisant: 'Trop peu d’accidents pour dégager une tendance',
  },

  /** "Détails techniques": statistic labels + one-line explanations. */
  tech: {
    z: 'Score Gi* (z)',
    zHelp:
      'Écart entre le nombre d’accidents de la zone (avec ses voisines) et la moyenne de la ville. Au-delà de 3, l’écart est très marqué.',
    p: 'p-value',
    pHelp:
      'Probabilité d’observer un tel écart par simple hasard. Plus elle est petite, plus le résultat est fiable.',
    significant: (alpha: string) => `Significatif (BH, α = ${alpha})`,
    significantHelp:
      'Oui si le résultat reste fiable après la correction de Benjamini-Hochberg, qui évite les faux positifs quand on teste des milliers de zones.',
    yes: 'oui',
    no: 'non',
    rank: 'Rang',
    rankHelp:
      'Position de la zone parmi toutes les zones analysées, de la plus dangereuse à la moins dangereuse.',
    cellId: 'ID H3',
    cellIdHelp: 'Identifiant de l’hexagone dans la grille H3 (résolution 9, environ 0,1 km²).',
    method: 'Méthode',
    methodHelp: 'Version du calcul qui a produit ces résultats.',
  },

  /** Summary sentence parts (domain/resume.ts → summarySentence()). */
  sentence: {
    inYears: (n: number) => `en ${n} an${n > 1 ? 's' : ''}`,
    inMonths: (n: number) => `en ${n} mois`,
    inYear: (year: string) => `en ${year}`,
    mostly: (range: string) => `surtout entre ${range}`,
    hourRange: (from: number, to: number) => `${from} h et ${to} h`,
    mainlyOn: (street: string) => `principalement sur ${street}`,
    topCause: (cause: string) => `Cause la plus fréquente : ${cause}.`,
  },

  weekdays: ['lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi', 'dimanche'],

  /** NYC "contributing factor" values that carry no information: never shown. */
  ignoredFactors: ['Unspecified', 'Does Not Apply'],

  /** NYC contributing factors → French. Unknown values are shown as-is. */
  factors: {
    'Accelerator Defective': 'Accélérateur défectueux',
    'Aggressive Driving/Road Rage': 'Conduite agressive',
    'Alcohol Involvement': 'Alcool',
    'Animals Action': 'Animal sur la chaussée',
    'Backing Unsafely': 'Marche arrière dangereuse',
    'Brakes Defective': 'Freins défectueux',
    'Cell Phone (hand-Held)': 'Téléphone tenu en main',
    'Cell Phone (hands-free)': 'Téléphone mains libres',
    'Driver Inattention/Distraction': 'Inattention du conducteur',
    'Driver Inexperience': 'Conducteur inexpérimenté',
    'Driverless/Runaway Vehicle': 'Véhicule sans conducteur',
    'Drugs (illegal)': 'Drogues',
    'Eating or Drinking': 'Manger ou boire au volant',
    'Failure to Keep Right': 'Ne pas serrer à droite',
    'Failure to Yield Right-of-Way': 'Refus de priorité',
    'Fatigued/Drowsy': 'Fatigue ou somnolence',
    'Fell Asleep': 'Endormissement au volant',
    'Following Too Closely': 'Distance de sécurité trop courte',
    Glare: 'Éblouissement',
    'Headlights Defective': 'Phares défectueux',
    Illnes: 'Malaise',
    Illness: 'Malaise',
    'Lane Marking Improper/Inadequate': 'Marquage au sol inadapté',
    'Listening/Using Headphones': 'Écouteurs sur les oreilles',
    'Lost Consciousness': 'Perte de connaissance',
    'Obstruction/Debris': 'Obstacle ou débris sur la chaussée',
    'Other Electronic Device': 'Autre appareil électronique',
    'Other Lighting Defects': 'Autre défaut d’éclairage',
    'Other Vehicular': 'Autre cause liée au véhicule',
    'Outside Car Distraction': 'Distraction extérieure au véhicule',
    'Oversized Vehicle': 'Véhicule hors gabarit',
    'Passenger Distraction': 'Distraction due à un passager',
    'Passing Too Closely': 'Dépassement trop serré',
    'Passing or Lane Usage Improper': 'Dépassement ou changement de voie dangereux',
    'Pavement Defective': 'Chaussée dégradée',
    'Pavement Slippery': 'Chaussée glissante',
    'Pedestrian/Bicyclist/Other Pedestrian Error/Confusion': 'Erreur d’un piéton ou d’un cycliste',
    'Physical Disability': 'Handicap physique',
    'Prescription Medication': 'Médicaments',
    'Reaction to Uninvolved Vehicle': 'Réaction à un autre véhicule',
    'Shoulders Defective/Improper': 'Accotement défectueux',
    'Steering Failure': 'Défaillance de la direction',
    Texting: 'SMS au volant',
    'Tinted Windows': 'Vitres teintées',
    'Tire Failure/Inadequate': 'Pneu défectueux',
    'Tow Hitch Defective': 'Attelage défectueux',
    'Traffic Control Device Improper/Non-Working': 'Feu ou panneau en panne',
    'Traffic Control Disregarded': 'Feu ou panneau non respecté',
    'Turning Improperly': 'Virage mal effectué',
    'Unsafe Lane Changing': 'Changement de voie dangereux',
    'Unsafe Speed': 'Vitesse excessive',
    'Using On Board Navigation Device': 'Utilisation du GPS',
    'Vehicle Vandalism': 'Vandalisme sur le véhicule',
    'View Obstructed/Limited': 'Visibilité réduite',
    'Windshield Inadequate': 'Pare-brise défectueux',
  } as Record<string, string>,
} as const;

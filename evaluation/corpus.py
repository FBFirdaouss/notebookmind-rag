"""Corpus d'evaluation : deux documents DOCX generes a la volee.

Les paragraphes sont volontairement factuels et auto-suffisants : chaque question du dataset
vise un ou deux paragraphes precis, ce qui rend les contextes de reference deterministes.
"""

from pathlib import Path

DOCUMENTS = {
    "reseaux.docx": [
        (
            "Le protocole TCP (Transmission Control Protocol) est un protocole de transport "
            "oriente connexion. Il garantit une livraison fiable et ordonnee des octets : les "
            "segments perdus sont retransmis et les donnees sont reassemblees dans l'ordre "
            "d'origine avant livraison a l'application."
        ),
        (
            "Le protocole UDP (User Datagram Protocol) est un protocole sans connexion. Il "
            "envoie des datagrammes independants, sans garantie de livraison, sans garantie "
            "d'ordre et sans retransmission. Son faible frais de fonctionnement le rend adapte "
            "aux flux temps reel comme la voix ou la video."
        ),
        (
            "Le protocole IP (Internet Protocol) assure l'adressage et le routage des paquets "
            "entre les reseaux. Chaque interface recoit une adresse IP ; les routeurs consultent "
            "leur table de routage pour choisir le prochain saut vers la destination."
        ),
        (
            "Le systeme DNS (Domain Name System) traduit les noms de domaines lisibles, comme "
            "www.example.fr, en adresses IP utilisables par les machines. Une resolution DNS "
            "comporte generalement une requete recursive puis des requetes iteratives vers les "
            "serveurs autoritatifs."
        ),
        (
            "Le protocole HTTP fonctionne en requete-reponse sur TCP : le client envoie une "
            "requete (methode, URL, en-tetes) et le serveur repond avec un code de statut, par "
            "exemple 200 pour un succes ou 404 si la ressource n'existe pas."
        ),
        (
            "La latence est le delai entre l'envoi d'une requete et la reception de la reponse. "
            "Elle comprend le temps de propagation, le temps de traitement et les temps "
            "d'attente dans les files des routeurs et des serveurs."
        ),
        (
            "La bande passante designe le debit maximal qu'un lien peut transporter. Le debit "
            "utile mesure est souvent inferieur au debit nominal a cause des en-tetes, des "
            "retransmissions et de la contention."
        ),
    ],
    "systemes.docx": [
        (
            "Un processus est un programme en cours d'execution possedant son propre espace "
            "d'adressage. Un thread (fil d'execution) est une unite d'ordonnancement partageant "
            "la memoire et les ressources de son processus avec les autres threads du meme "
            "processus."
        ),
        (
            "La memoire virtuelle permet a chaque processus de disposer d'un espace d'adressage "
            "lineaire. Le materiel traduit les adresses virtuelles en adresses physiques grace a "
            "la table des pages ; en l'absence de la page en memoire, une interruption de defaut "
            "de page permet de la charger depuis le disque."
        ),
        (
            "Un ordonnanceur decide quel processus ou thread s'execute sur le CPU. "
            "L'ordonnancement FIFO traite les taches dans leur ordre d'arrivee, tandis que "
            "l'ordonnancement en tourniquet (round-robin) attribue a chaque tache un quantum de "
            "temps avant de passer a la suivante."
        ),
        (
            "Un appel systeme (system call) est le point d'entree par lequel un programme "
            "demande un service au noyau, par exemple lire un fichier, allouer de la memoire ou "
            "creer un processus. Le passage en mode noyau protege le materiel."
        ),
        (
            "Un systeme de fichiers organise les donnees en fichiers et repertoires. Dans un "
            "inode sont stockes les metadonnees d'un fichier et les adresses de ses blocs de "
            "donnees ; le repertoire associe simplement un nom a un inode."
        ),
        (
            "La pagination divise l'espace d'adressage en pages de taille fixe, souvent 4 Ko. "
            "Le partitionnement en segments decoupe au contraire la memoire en zones logiques de "
            "tailles variables correspondant aux structures du programme."
        ),
    ],
}


def write_corpus(output_dir):
    """Genere les DOCX du corpus dans output_dir et retourne les chemins crees."""
    from docx import Document

    output = Path(output_dir)
    output.mkdir(parents=True, exist_ok=True)
    created = []
    for filename, paragraphs in DOCUMENTS.items():
        document = Document()
        document.add_heading(Path(filename).stem, level=1)
        for paragraph in paragraphs:
            document.add_paragraph(paragraph)
        path = output / filename
        document.save(str(path))
        created.append(path)
    return created


def document_text(filename):
    """Retourne le texte integral d'un document du corpus (nom de fichier ou titre)."""
    for name, paragraphs in DOCUMENTS.items():
        if name == filename or Path(name).stem == filename:
            return "\n".join(paragraphs)
    return None


def reference_contexts_for(paragraph_parts):
    """Retourne les paragraphes du corpus contenant toutes les fragments donnes."""
    wanted = [part.lower() for part in paragraph_parts]
    matches = []
    for paragraphs in DOCUMENTS.values():
        for paragraph in paragraphs:
            haystack = paragraph.lower()
            if all(fragment in haystack for fragment in wanted):
                matches.append(paragraph)
    return matches

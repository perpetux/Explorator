"""Finché gallery-dl non è stato scaricato: i certificati sono quelli che accompagnano Python."""
import os


def where():
    return os.environ["SSL_CERT_FILE"]


def contents():
    with open(where(), encoding="ascii") as f:
        return f.read()

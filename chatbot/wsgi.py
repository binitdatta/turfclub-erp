"""Production entry point: gunicorn -w 2 -k gthread --threads 8 -b 0.0.0.0:8120 --timeout 180 wsgi:app"""
from turfbot import create_app

app = create_app()

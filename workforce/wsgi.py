"""Production entry point (scheduler in its own worker process):
    WORKFORCE_SCHEDULER=off gunicorn -w 2 -k gthread --threads 8 -b 0.0.0.0:8121 --timeout 120 wsgi:app
    python -m workforce.worker
"""
from workforce import create_app

app = create_app()

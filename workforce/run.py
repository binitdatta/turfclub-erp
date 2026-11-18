"""Development server: python run.py  (http://localhost:8121). Also runs the 24/7 scheduler unless WORKFORCE_SCHEDULER=off."""
from workforce import create_app

app = create_app()

if __name__ == "__main__":
    cfg = app.config["WORKFORCE"]
    # no reloader: it would start a second process with a second scheduler
    app.run(host="0.0.0.0", port=cfg.PORT, debug=False, threaded=True, use_reloader=False)

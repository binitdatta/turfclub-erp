"""Development server: python run.py  (http://localhost:8120)."""
from turfbot import create_app

app = create_app()

if __name__ == "__main__":
    cfg = app.config["TURFBOT"]
    app.run(host="0.0.0.0", port=cfg.PORT, debug=False, threaded=True)

"""Lit google-services.json et remplit PushConfig.java. Usage : python firebase_config.py chemin/vers/google-services.json"""
import json
import pathlib
import sys

data = json.load(open(sys.argv[1], encoding="utf-8"))
client = next((c for c in data["client"]
               if c["client_info"]["android_client_info"]["package_name"] == "fr.sychat.app"), None)
if client is None:
    sys.exit("Ce fichier ne contient pas l'application fr.sychat.app")

target = pathlib.Path(__file__).parent / "app/src/main/java/fr/sychat/app/PushConfig.java"
target.write_text(f'''package fr.sychat.app;

/** Rempli automatiquement par firebase_config.py. */
final class PushConfig {{
    static final String APP_ID = "{client["client_info"]["mobilesdk_app_id"]}";
    static final String API_KEY = "{client["api_key"][0]["current_key"]}";
    static final String PROJECT_ID = "{data["project_info"]["project_id"]}";
    static final String SENDER_ID = "{data["project_info"]["project_number"]}";
}}
''', encoding="utf-8")
print("Firebase configuré")

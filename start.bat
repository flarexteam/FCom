@echo off
cd /d %~dp0
set FCOM_SERVICE_ACCOUNT=D:\FComData\service.json
set FCOM_DB_URL=https://fcom-34d0c-default-rtdb.europe-west1.firebasedatabase.app
set FCOM_SMTP_USER=truststackagent@gmail.com
set FCOM_SMTP_PASS=nimbus2025
if not exist venv python -m venv venv
venv\Scripts\python -m pip install -q fastapi uvicorn firebase-admin
venv\Scripts\python -m uvicorn server:app --host 127.0.0.1 --port 8080
pause

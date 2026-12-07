# FCom notes

## Not implemented yet
- Voice and video calls: WebRTC media and signaling through Firebase Realtime Database. CallScreen is UI only.
- Live location sharing: the switch in Settings stores the setting and requests permission only.
- Alternative app icons.
- Profile avatar and bio are not visible to contacts, only name and code are synced.
- Message delivery status DELIVERED is not written, only SENT and READ.
- Email sign-in: client (CodeApi, AuthViewModel) must call /auth/send-code and /auth/verify-code and then signInWithCustomToken with the returned token.

## Server
- server/server.py (FastAPI): email codes, chunked file upload (300 MB, 16 MB chunks), file download, FCM push.
- Environment: FCOM_SERVICE_ACCOUNT, FCOM_DB_URL, FCOM_SMTP_USER, FCOM_SMTP_PASS, optional FCOM_DATA_DIR (default D:\FComData), FCOM_SMTP_HOST.
- Run: uvicorn server:app --host 0.0.0.0 --port 8080
- Cloudflare limits one request body to 100 MB on free plans, so uploads are chunked.

## Firebase
- database.rules.json must be published in Realtime Database rules.
- AppConfig.SERVER_URL and AppConfig.GIPHY_API_KEY must be filled.

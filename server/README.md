# Local HTTPS sync server

The server stores health data on the PC. It has no network read endpoint. Use
only on a trusted LAN: do not forward the port on the router, and restrict it
to the home network with the PC firewall. Protect and encrypt the PC disk,
secrets and backups. Docker volume contents are not encrypted automatically.

## Certificate and token

Install Docker Compose and OpenSSL. Choose a stable LAN IP for the PC and
substitute it below. These commands create a dedicated local CA and a server
certificate with that IP in its subjectAltName; keep both private keys on the
PC, and never distribute them to the phone.

```sh
umask 077
mkdir -p "$HOME/.emicrania-server"
cd "$HOME/.emicrania-server"
LAN_IP=192.168.1.10  # replace with the PC's stable LAN IP
openssl req -x509 -newkey rsa:4096 -sha256 -nodes -days 3650 \
  -keyout ca.key -out ca.crt -subj "/CN=Emicrania local CA" \
  -addext "basicConstraints=critical,CA:TRUE"
openssl req -new -newkey rsa:2048 -nodes -keyout server.key \
  -out server.csr -subj "/CN=Emicrania server"
printf 'subjectAltName=IP:%s\nextendedKeyUsage=serverAuth\n' "$LAN_IP" > server.ext
openssl x509 -req -in server.csr -CA ca.crt -CAkey ca.key -CAcreateserial \
  -out server.crt -days 365 -sha256 -extfile server.ext
openssl rand -hex 32 > api-token
chmod 600 ca.key server.key api-token
```

For a DNS address use `DNS:hostname` in `server.ext` instead. Renew the server
certificate before expiry. Provide `ca.crt` to the phone through a verified
channel; the client must trust only this CA and verify the configured
hostname/IP and certificate validity. Never disable TLS verification.

## Run

From this `server/` directory, in the same shell:

```sh
export TLS_CERT_FILE="$HOME/.emicrania-server/server.crt"
export TLS_KEY_FILE="$HOME/.emicrania-server/server.key"
export API_TOKEN="$(cat "$HOME/.emicrania-server/api-token")"
export SYNC_PORT=8443  # optional LAN port, default 8443
docker compose up -d --build
docker compose ps
docker compose logs
```

Configure the future client with `https://<LAN_IP>:8443`, the public CA and
the same token (adjust the port if changed). Treat environment variables and
Docker container inspection as sensitive; do not commit secrets. Compose
requires a nonempty `API_TOKEN`; the server additionally requires at least
32 printable ASCII characters and rejects whitespace and non-ASCII tokens.
Stop with `docker compose down` (without `-v`): the
named `sync-data` volume persists across restarts. For a consistent backup,
stop the container before copying the SQLite database from the volume, or use
SQLite's backup API. Encrypt backups and protect them separately.

## API

Send `POST /api/v1/sync` over HTTPS with `Authorization: Bearer <token>` and
`Content-Type: application/json`. The only top-level field is `records`, a
nonempty array of at most 100 records; the request body is limited to 128 KiB.
For example:

```json
{"records":[{"id":"74c4fbc3-314f-4a1a-ae92-505c77ed75be","occurred_at":"2026-11-25T09:00:00Z","aura":true,"medication_id":null,"medication_name":null,"effect":"not_applicable","revision":1}]}
```

Each record requires these fields: canonical lowercase UUID `id`, valid UTC
`occurred_at` in `YYYY-MM-DDTHH:MM:SS[.ffffff]Z` form, boolean `aura`, positive
64-bit integer `revision`, and `medication_id`, `medication_name`, `effect`.
For no medication both medication fields are `null` and effect is
`not_applicable`. Otherwise both are nonempty strings of at most 200 characters
without surrounding whitespace or control characters, and effect is `yes`,
`no`, or `pending`. IDs cannot repeat within a batch.

Two optional fields are supported: `intensity` (integer 1, 2, or 3) and
`associated_symptoms` (free text, including line breaks, at most 1000 characters).
Legacy records without these fields remain valid; omitted fields are not
filled in, preserving identical retries of older records. Unknown fields
are rejected. Rebuild the server before syncing an app that sends these fields.
No database migration is needed on the server because record content is JSON.

A committed batch returns `200` and `{"accepted":[{"id":"...","revision":1}]}`.
Identical retries succeed; older revisions and equal revisions with different
content return `409` (`stale_revision` or `revision_content_mismatch`) and
roll back the entire batch. Malformed input returns `400`, bad credentials
`401`, oversized bodies `413`, and unsupported media types `415`; errors do
not include record contents. No request bodies or tokens are logged.

## Tests

With Python 3.9+ and OpenSSL installed locally:

```sh
cd server
python3 -m unittest -v test_app
```

# ZORFLY Music API

Cloudflare Worker aggregator for legal music discovery.

## Deploy
1. Install Wrangler: `npm install -g wrangler`
2. From this folder run: `wrangler login`
3. Deploy: `wrangler deploy`
4. Set the deployed URL as `ZORFLY_API_BASE_URL` in the Android app configuration.

## Endpoints
- `GET /health`
- `GET /search?q=artist%20song&country=id`
- `GET /trending?country=id`

## Providers
- Audius: searchable catalog and streams where available.
- Apple/iTunes Search + RSS charts: metadata, artwork and 30-second previews where available.
- Deezer: metadata and 30-second previews where available.

Results are deduplicated by ISRC when available, otherwise normalized title + artist. The API does not bypass DRM, paywalls, regional restrictions or copyright controls. It does not promise every commercially released song or full-length playback.

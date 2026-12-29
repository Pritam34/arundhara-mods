// Zero-dependency Cloudflare Worker for Google Play Integrity token decoding.
// Paste directly into Cloudflare Dashboard -> Compute -> Workers & Pages -> Create Worker.

function b64url(input) {
    const bytes = typeof input === 'string' ? new TextEncoder().encode(input) : new Uint8Array(input);
    let bin = '';
    for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function importPrivateKey(pem) {
    const clean = pem
        .replace(/-----BEGIN PRIVATE KEY-----/g, '')
        .replace(/-----END PRIVATE KEY-----/g, '')
        .replace(/\s+/g, '');
    const bin = atob(clean);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return crypto.subtle.importKey(
        'pkcs8',
        bytes.buffer,
        { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
        false,
        ['sign']
    );
}

async function getGoogleAccessToken(creds) {
    const now = Math.floor(Date.now() / 1000);
    const header = b64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
    const claim = b64url(JSON.stringify({
        iss: creds.client_email,
        scope: 'https://www.googleapis.com/auth/playintegrity',
        aud: 'https://oauth2.googleapis.com/token',
        iat: now,
        exp: now + 3600
    }));
    const signingInput = `${header}.${claim}`;
    const key = await importPrivateKey(creds.private_key);
    const sig = await crypto.subtle.sign(
        'RSASSA-PKCS1-v1_5',
        key,
        new TextEncoder().encode(signingInput)
    );
    const jwt = `${signingInput}.${b64url(sig)}`;

    const tokenRes = await fetch('https://oauth2.googleapis.com/token', {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${jwt}`
    });
    const tokenJson = await tokenRes.json();
    if (!tokenJson.access_token) {
        throw new Error(tokenJson.error_description || tokenJson.error || 'OAuth token request failed');
    }
    return tokenJson.access_token;
}

async function decodeIntegrityToken(integrityToken, env) {
    const packageName = env.PACKAGE_NAME || 'com.arundharamods.detector';
    if (!env.GOOGLE_APPLICATION_CREDENTIALS) {
        throw new Error('GOOGLE_APPLICATION_CREDENTIALS secret is not set in Worker Variables.');
    }
    const creds = JSON.parse(env.GOOGLE_APPLICATION_CREDENTIALS);
    const googleToken = await getGoogleAccessToken(creds);

    const res = await fetch(`https://playintegrity.googleapis.com/v1/${packageName}:decodeIntegrityToken`, {
        method: 'POST',
        headers: {
            'Authorization': `Bearer ${googleToken}`,
            'Content-Type': 'application/json'
        },
        body: JSON.stringify({ integrity_token: integrityToken })
    });

    const resJson = await res.json();
    if ('error' in resJson) {
        throw new Error(resJson.error.message);
    }
    if (!('tokenPayloadExternal' in resJson)) {
        throw new Error('Google API Response did not contain tokenPayloadExternal.');
    }
    return resJson.tokenPayloadExternal;
}

export default {
    async fetch(request, env) {
        const url = new URL(request.url);
        let token = url.searchParams.get('token');
        if (!token && request.method === 'POST') {
            const body = await request.json().catch(() => ({}));
            token = body.token;
        }
        if (!token) {
            return Response.json({ error: 'Missing integrity token' }, { status: 400 });
        }
        try {
            const payload = await decodeIntegrityToken(token, env);
            return Response.json(payload, { status: 200 });
        } catch (e) {
            return Response.json({ error: 'Google API Error: ' + e.message }, { status: 200 });
        }
    }
};

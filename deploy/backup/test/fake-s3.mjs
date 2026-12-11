// Fake S3 target for the backup scripts (OPS-11). Node, no dependencies. A subset of S3 on one port, files in a folder:
// PUT, GET, HEAD, DELETE, ListObjectsV2 (?list-type=2&prefix=) and copy (PUT with x-amz-copy-source).
// A request without an "AWS4-HMAC-SHA256" Authorization for the expected access key id, or without x-amz-content-sha256,
// gets 403; the signature itself is not verified.
//
//   node fake-s3.mjs [--port <n>] [--root <dir>] [--access-key <id>] [--host <address>]
//   (defaults: a free port, a new temporary folder, FAKE_S3_ACCESS_KEY or "fake-access-key", 127.0.0.1; a container
//   that must reach it needs --host 0.0.0.0 inside a container on its network)
// It prints "listening <port> <root>" on stdout once ready. Path style: /<bucket>/<key>.
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const args = process.argv.slice(2);
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`);
  return i >= 0 ? args[i + 1] : fallback;
};
const accessKey = opt('access-key', process.env.FAKE_S3_ACCESS_KEY || 'fake-access-key');
const root = path.resolve(opt('root', fs.mkdtempSync(path.join(os.tmpdir(), 'fake-s3-'))));
fs.mkdirSync(root, { recursive: true });

const xml = (body) => `<?xml version="1.0" encoding="UTF-8"?>\n${body}`;
const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

function send(res, status, body = '', type = 'application/xml') {
  res.writeHead(status, { 'content-type': type, 'content-length': Buffer.byteLength(body) });
  res.end(body);
}
function error(res, status, code, message) {
  send(res, status, xml(`<Error><Code>${code}</Code><Message>${esc(message)}</Message></Error>`));
}

// Maps "bucket/key" to a file below root; null when it would leave the root.
function fileFor(bucketAndKey) {
  const file = path.resolve(root, bucketAndKey);
  return file.startsWith(root + path.sep) ? file : null;
}

function* walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) yield* walk(full);
    else yield full;
  }
}

function authorised(req) {
  const auth = req.headers.authorization || '';
  const ok = auth.startsWith('AWS4-HMAC-SHA256 ') && auth.includes(`Credential=${accessKey}/`);
  return ok && Boolean(req.headers['x-amz-content-sha256']);
}

const server = http.createServer((req, res) => {
  const chunks = [];
  req.on('data', (c) => chunks.push(c));
  req.on('end', () => {
    try {
      handle(req, res, Buffer.concat(chunks));
    } catch (e) {
      error(res, 500, 'InternalError', String(e));
    }
  });
});

function handle(req, res, body) {
  if (!authorised(req)) return error(res, 403, 'AccessDenied', 'missing or wrong AWS4-HMAC-SHA256 authorisation');
  const url = new URL(req.url, 'http://fake');
  const [bucket, ...rest] = decodeURIComponent(url.pathname).replace(/^\//, '').split('/');
  const key = rest.join('/');
  if (!bucket) return error(res, 400, 'InvalidRequest', 'no bucket');

  if (req.method === 'GET' && key === '' && url.searchParams.get('list-type') === '2') {
    const prefix = url.searchParams.get('prefix') || '';
    const bucketDir = path.join(root, bucket);
    const items = fs.existsSync(bucketDir) ? [...walk(bucketDir)] : [];
    const keys = items
      .map((f) => path.relative(bucketDir, f).split(path.sep).join('/'))
      .filter((k) => k.startsWith(prefix))
      .sort();
    const contents = keys
      .map((k) => {
        const st = fs.statSync(path.join(bucketDir, k));
        return `<Contents><Key>${esc(k)}</Key><LastModified>${st.mtime.toISOString()}</LastModified><Size>${st.size}</Size></Contents>`;
      })
      .join('');
    return send(
      res,
      200,
      xml(
        `<ListBucketResult><Name>${esc(bucket)}</Name><Prefix>${esc(prefix)}</Prefix><KeyCount>${keys.length}</KeyCount>` +
          `<MaxKeys>1000</MaxKeys><IsTruncated>false</IsTruncated>${contents}</ListBucketResult>`,
      ),
    );
  }

  const file = key ? fileFor(`${bucket}/${key}`) : null;
  if (!file) return error(res, 400, 'InvalidRequest', 'bad key');

  switch (req.method) {
    case 'PUT': {
      const source = req.headers['x-amz-copy-source'];
      let data = body;
      if (source) {
        const from = fileFor(decodeURIComponent(String(source)).replace(/^\//, ''));
        if (!from || !fs.existsSync(from)) return error(res, 404, 'NoSuchKey', 'copy source not found');
        data = fs.readFileSync(from);
      }
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file, data);
      if (source) {
        return send(res, 200, xml(`<CopyObjectResult><LastModified>${new Date().toISOString()}</LastModified></CopyObjectResult>`));
      }
      return send(res, 200);
    }
    case 'GET':
    case 'HEAD': {
      if (!fs.existsSync(file)) return error(res, 404, 'NoSuchKey', 'not found');
      const data = fs.readFileSync(file);
      res.writeHead(200, { 'content-type': 'application/octet-stream', 'content-length': data.length });
      return res.end(req.method === 'HEAD' ? undefined : data);
    }
    case 'DELETE':
      fs.rmSync(file, { force: true });
      return send(res, 204);
    default:
      return error(res, 405, 'MethodNotAllowed', req.method);
  }
}

server.listen(Number(opt('port', '0')), opt('host', '127.0.0.1'), () => {
  console.log(`listening ${server.address().port} ${root}`);
});

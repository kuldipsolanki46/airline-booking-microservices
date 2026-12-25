let session = null;
let generation = 0;
let refreshing = null;
let onExpired = () => {};
export const setExpiredHandler = fn => { onExpired = fn; };
export function setSession(tokens) { generation++; session = tokens; refreshing = null; }
export function clearSession() { setSession(null); }
export class ApiError extends Error {
  constructor(status, body) {
    super(body?.message || body?.failureReason || body?.error || `Request failed (HTTP ${status})`);
    this.status = status; this.body = body;
  }
}
async function request(path, options = {}, token) {
  const headers = new Headers(options.headers);
  if (options.body !== undefined) headers.set('Content-Type', 'application/json');
  if (token) headers.set('Authorization', 'Bearer ' + token);
  const response = await fetch('/api/v1' + path, {
    ...options, headers, body: options.body === undefined ? undefined : JSON.stringify(options.body)
  });
  const raw = await response.text();
  let body = null;
  try { body = raw ? JSON.parse(raw) : null; } catch { body = {message: raw}; }
  if (!response.ok) throw new ApiError(response.status, body);
  return body;
}
async function renew() {
  if (refreshing) return refreshing;
  if (!session?.refreshToken) throw new Error('Please sign in again.');
  const g = generation;
  const pending = request('/auth/refresh', {method:'POST',body:{refreshToken:session.refreshToken}})
    .then(tokens => {
      if (g !== generation) throw new Error('Session changed.');
      session = tokens;
      return tokens.accessToken;
    }).catch(error => {
      // A temporary network failure should not discard a valid refresh token.
      if (g === generation && (error.status === 401 || error.status === 403)) {
        clearSession(); onExpired();
      }
      throw error;
    }).finally(() => { if (refreshing === pending) refreshing = null; });
  refreshing = pending;
  return pending;
}
export async function api(path, options = {}, authenticated = false) {
  if (!authenticated) return request(path, options);
  const g = generation;
  const token = session?.accessToken;
  if (!token) throw new Error('Please sign in first.');
  try { return await request(path, options, token); }
  catch(error) {
    if (error.status !== 401 || g !== generation) throw error;
    const fresh = session?.accessToken !== token ? session?.accessToken : await renew();
    if (g !== generation || !fresh) throw new Error('Session changed.');
    return request(path, options, fresh);
  }
}
export async function login(credentials) {
  const tokens = await api('/auth/login', {method:'POST',body:credentials});
  setSession(tokens);
  try { return await api('/auth/me', {}, true); }
  catch(error) { clearSession(); throw error; }
}
export async function logout() {
  // Finish any already-started refresh before revoking the current refresh token.
  if (refreshing) { try { await refreshing; } catch {} }
  const refreshToken = session?.refreshToken;
  clearSession();
  if (refreshToken) await api('/auth/logout',{method:'POST',body:{refreshToken}});
}
export function idempotencyKey() {
  if (globalThis.crypto?.randomUUID) return crypto.randomUUID();
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6]=(bytes[6]&15)|64; bytes[8]=(bytes[8]&63)|128;
  const h=Array.from(bytes,b=>b.toString(16).padStart(2,'0')).join('');
  return `${h.slice(0,8)}-${h.slice(8,12)}-${h.slice(12,16)}-${h.slice(16,20)}-${h.slice(20)}`;
}

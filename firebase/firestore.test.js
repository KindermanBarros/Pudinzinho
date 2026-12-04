import { before, after, beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, setDoc, updateDoc, deleteDoc, getDoc, getDocs, collection, query, where, Timestamp, writeBatch, serverTimestamp } from 'firebase/firestore';
import assert from 'node:assert/strict';

let environment;
const kinderman = '31owpvi6woahif2uq4jcpu6q2r5m';
const lyndsay = 'lyndsay000';
const play = () => ({
  trackUri: `spotify:track:${'a'.repeat(22)}`, title: 'Song', artistsJson: '["Artist"]',
  playedAt: Timestamp.now(), durationMs: 180000, recordedAt: Timestamp.now(),
});
const account = (email, verified = true, provider = 'google.com') => environment
  .authenticatedContext(email, { email, email_verified: verified, firebase: { sign_in_provider: provider } }).firestore();
const own = (db, id = 'a'.repeat(64)) => doc(db, `recaps/${kinderman}/plays/${id}`);

before(async () => {
  environment = await initializeTestEnvironment({ projectId: 'demo-pudinzinho', firestore: {
    host: '127.0.0.1', port: 8088, rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8'),
  } });
});
after(async () => { if (environment) await environment.cleanup(); });
beforeEach(async () => {
  await environment.clearFirestore();
  await environment.withSecurityRulesDisabled(async context => {
    for (const id of [kinderman, lyndsay]) await setDoc(doc(context.firestore(), `recaps/${id}`), { updatedAt: Timestamp.now() });
  });
});

test('only the two verified Google accounts may read; each writes its own Spotify account', async () => {
  const first = account('kindbarros@gmail.com');
  const second = account('lyndsaym49@gmail.com');
  await assertSucceeds(setDoc(doc(first, `recaps/${kinderman}`), { updatedAt: Timestamp.now() }));
  await assertSucceeds(setDoc(own(first), play()));
  await assertSucceeds(getDoc(own(second)));
  await assertSucceeds(getDocs(query(collection(second, `recaps/${kinderman}/plays`),
    where('recordedAt', '>=', Timestamp.fromMillis(Date.now() - 86400000)))));
  await assertSucceeds(setDoc(doc(second, `recaps/${lyndsay}/plays/${'b'.repeat(64)}`), play()));
  await assertFails(setDoc(own(second), play()));
  await assertFails(deleteDoc(own(second)));
  await assertSucceeds(deleteDoc(own(first)));
});

test('rejects outsiders, anonymous access, unverified emails, aliases and non-Google tokens', async () => {
  const denied = [environment.unauthenticatedContext().firestore(), account('other@gmail.com'),
    account('kindbarros@gmail.com', false), account('kindbarros@gmail.com', true, 'password'),
    account('kindbarros+alias@gmail.com')];
  for (const db of denied) {
    await assertFails(getDoc(own(db)));
    await assertFails(getDocs(collection(db, `recaps/${kinderman}/plays`)));
    await assertFails(setDoc(own(db), play()));
  }
});

test('validates every create/update and rejects pollution, bad types and oversized fields', async () => {
  const db = account('kindbarros@gmail.com');
  for (const patch of [{ title: 'x'.repeat(201) }, { artistsJson: 'x'.repeat(6001) },
    { durationMs: -1 }, { playedAt: 'yesterday' }, { admin: true }, { ownerUid: 'other' }]) {
    await assertFails(setDoc(own(db, 'b'.repeat(64)), { ...play(), ...patch }));
  }
  await assertSucceeds(setDoc(own(db), play()));
  await assertSucceeds(updateDoc(own(db), { title: 'Updated title' }));
  for (const patch of [{ title: 'x'.repeat(201) }, { durationMs: '1' }, { admin: true },
    { trackUri: `spotify:track:${'b'.repeat(22)}` }]) {
    await assertFails(updateDoc(own(db), patch));
  }
  await assertFails(setDoc(own(db), { title: 'Missing required fields' }));
  await assertFails(setDoc(doc(db, `recaps/${kinderman}`), { updatedAt: 'now' }));
  await assertFails(setDoc(doc(db, 'users/uid'), { admin: true }));
});

test('rejects forged timestamps and orphaned records', async () => {
  const db = account('kindbarros@gmail.com');
  for (const patch of [
    { playedAt: Timestamp.fromMillis(Date.now() + 3600000) },
    { playedAt: Timestamp.fromMillis(Date.now() - 9 * 86400000) },
    { recordedAt: Timestamp.fromMillis(Date.now() - 3600000) },
  ]) await assertFails(setDoc(own(db), { ...play(), ...patch }));
  await assertSucceeds(setDoc(own(db), play()));
  await assertSucceeds(deleteDoc(doc(db, `recaps/${kinderman}`)));
  await assertFails(getDoc(own(db)));
  await assertFails(setDoc(own(db, 'b'.repeat(64)), play()));
});

test('accepts batched observations and server timestamps within database rule access limits', async () => {
  const db = account('kindbarros@gmail.com');
  const batch = writeBatch(db);
  for (let index = 0; index < 200; index++) {
    batch.set(own(db, index.toString(16).padStart(64, '0')), { ...play(), recordedAt: serverTimestamp() });
  }
  batch.set(doc(db, `recaps/${kinderman}`), { updatedAt: serverTimestamp() });
  await assertSucceeds(batch.commit());
});

test('REST commit and paginated query match the Android client contract', async () => {
  const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const token = `${encode({ alg: 'none', typ: 'JWT' })}.${encode({
    aud: 'demo-pudinzinho', iss: 'https://securetoken.google.com/demo-pudinzinho',
    sub: 'rest-fixture', user_id: 'rest-fixture', iat: now, exp: now + 3600, auth_time: now,
    email: 'kindbarros@gmail.com', email_verified: true,
    firebase: { sign_in_provider: 'google.com', identities: {} },
  })}.`;
  const root = 'projects/demo-pudinzinho/databases/(default)/documents';
  const base = `http://127.0.0.1:8088/v1/${root}`;
  const call = (url, body) => fetch(url, { method: 'POST',
    headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
    body: JSON.stringify(body) });
  const name = `${root}/recaps/${kinderman}/plays/${'f'.repeat(64)}`;
  const result = await call(`${base}:commit`, { writes: [
    { update: { name, fields: {
      trackUri: { stringValue: `spotify:track:${'a'.repeat(22)}` }, title: { stringValue: 'REST song' },
      artistsJson: { stringValue: '["Artist"]' }, durationMs: { integerValue: '180000' },
      playedAt: { timestampValue: new Date().toISOString() },
    } }, updateTransforms: [{ fieldPath: 'recordedAt', setToServerValue: 'REQUEST_TIME' }] },
    { update: { name: `${root}/recaps/${kinderman}`, fields: {} },
      updateTransforms: [{ fieldPath: 'updatedAt', setToServerValue: 'REQUEST_TIME' }] },
  ] });
  assert.equal(result.status, 200, await result.text());
  const response = await call(`${base}/recaps/${kinderman}:runQuery`, { structuredQuery: {
    from: [{ collectionId: 'plays' }], limit: 500,
    where: { fieldFilter: { field: { fieldPath: 'recordedAt' }, op: 'GREATER_THAN_OR_EQUAL',
      value: { timestampValue: new Date(Date.now() - 86400000).toISOString() } } },
    orderBy: [{ field: { fieldPath: 'recordedAt' }, direction: 'ASCENDING' },
      { field: { fieldPath: '__name__' }, direction: 'ASCENDING' }],
  } });
  assert.equal(response.status, 200);
  const documents = (await response.json()).filter(row => row.document);
  assert.equal(documents.length, 1);
  assert.equal(documents[0].document.name, name);
});

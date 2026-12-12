import { before, after, beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, setDoc, updateDoc, deleteDoc, getDoc, getDocs, collection, query, where, Timestamp, writeBatch, serverTimestamp } from 'firebase/firestore';
import assert from 'node:assert/strict';

const brotherEmail = 'guest@example.invalid';
const liteUser = (uid = 'brother-uid', email = brotherEmail, verified = true, provider = 'google.com') =>
  environment.authenticatedContext(uid, { email, email_verified: verified,
    firebase: { sign_in_provider: provider } }).firestore();
const liteRoot = (db, uid = 'brother-uid') => doc(db, `liteObservedRecaps/${uid}`);
const litePlay = (db, uid = 'brother-uid') => doc(db, `liteObservedRecaps/${uid}/plays/${'a'.repeat(64)}`);
async function seedLite(db, patch = {}, uid = 'brother-uid') {
  const batch = writeBatch(db);
  batch.set(liteRoot(db, uid), { updatedAt: serverTimestamp() });
  batch.set(litePlay(db, uid), { ...sdkPlay(), ...patch });
  return batch.commit();
}

test('Lite sync reads and queries only the verified user UID, retaining SDK timing validation', async () => {
  const db = liteUser();
  await assertSucceeds(seedLite(db));
  await assertSucceeds(getDoc(liteRoot(db)));
  await assertSucceeds(getDoc(litePlay(db)));
  await assertSucceeds(getDocs(query(collection(db, 'liteObservedRecaps/brother-uid/plays'),
    where('recordedAt', '>=', Timestamp.fromMillis(0)))));
  await assertSucceeds(updateDoc(litePlay(db), { listenedMs: 800,
    observedUntil: Timestamp.now(), recordedAt: serverTimestamp() }));
  for (const patch of [{ listenedMs: -1 }, { listenedMs: 100 }, { title: 'x'.repeat(201) },
    { durationMs: 'wrong' }, { ownerUid: 'other' }, { playedAt: Timestamp.now() },
    { observedUntil: Timestamp.fromMillis(Date.now() + 86400000) }]) {
    await assertFails(updateDoc(litePlay(db), { ...patch, recordedAt: serverTimestamp() }));
  }
  for (const patch of [{ album: 5 }, { extra: true }, { artistsJson: 'x'.repeat(6001) },
    { recordedAt: Timestamp.fromMillis(0) }]) await assertFails(seedLite(db, patch));
  await assertFails(setDoc(liteRoot(db), { updatedAt: serverTimestamp(), admin: true }));
  await assertFails(setDoc(litePlay(db), { title: 'missing required fields' }));
  await assertFails(getDocs(collection(db, 'liteObservedRecaps')));
  await assertSucceeds(deleteDoc(litePlay(db)));
  await assertSucceeds(deleteDoc(liteRoot(db)));
  await assertFails(getDoc(litePlay(db)));
});

test('Lite rejects anonymous, unverified, wrong provider, original users and other UIDs', async () => {
  await assertSucceeds(seedLite(liteUser()));
  for (const denied of [environment.unauthenticatedContext().firestore(),
    liteUser('brother-uid', brotherEmail, false), liteUser('brother-uid', brotherEmail, true, 'password'),
    liteUser('other-uid'), liteUser('brother-uid', 'denied3@example.invalid'), liteUser('brother-uid', 'denied0@example.invalid'),
    account('member-a@example.invalid'), account('member-b@example.invalid')]) {
    await assertFails(getDoc(liteRoot(denied)));
    await assertFails(getDoc(litePlay(denied)));
    await assertFails(seedLite(denied));
    await assertFails(deleteDoc(litePlay(denied)));
  }
  await assertFails(seedLite(liteUser(), {}, 'another-user'));
});

test('Lite identity cannot access any base collection, even by knowing original Spotify IDs', async () => {
  const db = liteUser();
  for (const path of [`recaps/${memberA}`, `recaps/${memberB}`, `observedRecaps/${memberA}`,
    `observedRecaps/${memberA}/plays/${'a'.repeat(64)}`, `observedNowPlaying/${memberA}`,
    `lastPlayed/${memberA}`, `sharedLikes/${memberA}/parts/manifest`,
    'lyricsPublicationQuota/global', `lyricsPublications/${'a'.repeat(64)}`]) {
    await assertFails(getDoc(doc(db, path)));
    await assertFails(setDoc(doc(db, path), { updatedAt: serverTimestamp() }));
    await assertFails(deleteDoc(doc(db, path)));
  }
});

test('Lite now playing is private with strict schema, position bounds and update throttling', async () => {
  const db = liteUser();
  const ref = doc(db, 'liteObservedNowPlaying/brother-uid');
  const data = { trackUri: `spotify:track:${'a'.repeat(22)}`, title: 'Song', artist: 'Artist',
    album: 'Album', observedAt: Timestamp.now(), updatedAt: serverTimestamp(), durationMs: 60000,
    positionMs: 1000, playing: true };
  await assertFails(setDoc(ref, { ...data, positionMs: 60001 }));
  await assertFails(setDoc(ref, { ...data, email: brotherEmail }));
  await assertSucceeds(setDoc(ref, data));
  await assertSucceeds(getDoc(ref));
  await assertFails(updateDoc(ref, { positionMs: 2000, updatedAt: serverTimestamp() }));
  await assertFails(getDoc(doc(liteUser('other-uid'), 'liteObservedNowPlaying/brother-uid')));
  await assertSucceeds(deleteDoc(ref));
});

const sdkPlayRef = db => doc(db, `observedRecaps/${memberA}/plays/${'a'.repeat(64)}`);
function sdkPlay() {
  return { ...play(), playedAt: Timestamp.fromMillis(Date.now() - 1000), recordedAt: serverTimestamp(),
    album: 'Album', listenedMs: 500, observedUntil: Timestamp.now() };
}
async function seedSdk(db, data = sdkPlay()) {
  const batch = writeBatch(db);
  batch.set(doc(db, `observedRecaps/${memberA}`), { updatedAt: serverTimestamp() });
  batch.set(sdkPlayRef(db), data);
  return batch.commit();
}

test('SDK observations use Google ownership without a Spotify token and isolate mutable timing', async () => {
  const db = account('member-a@example.invalid');
  const peer = account('member-b@example.invalid');
  await assertSucceeds(seedSdk(db));
  await assertSucceeds(getDoc(sdkPlayRef(peer)));
  await assertSucceeds(getDocs(query(collection(peer, `observedRecaps/${memberA}/plays`),
    where('recordedAt', '>=', Timestamp.fromMillis(0)))));
  await assertSucceeds(updateDoc(sdkPlayRef(db), { listenedMs: 800, observedUntil: Timestamp.now(), recordedAt: serverTimestamp() }));
  await assertFails(updateDoc(sdkPlayRef(peer), { listenedMs: 900, recordedAt: serverTimestamp() }));
  for (const patch of [{ listenedMs: 100 }, { listenedMs: -1 }, { listenedMs: 86400001 },
    { trackUri: `spotify:track:${'b'.repeat(22)}` }, { playedAt: Timestamp.now() }, { extra: true }]) {
    await assertFails(updateDoc(sdkPlayRef(db), { ...patch, recordedAt: serverTimestamp() }));
  }
});

test('SDK observations reject missing fields, fabricated clocks and unverified identities', async () => {
  const db = account('member-a@example.invalid');
  for (const patch of [{ album: 4 }, { artistsJson: 'x'.repeat(6001) }, { listenedMs: 500000 },
    { observedUntil: Timestamp.fromMillis(Date.now() + 86400000) }, { recordedAt: Timestamp.fromMillis(0) }]) {
    await assertFails(seedSdk(db, { ...sdkPlay(), ...patch }));
  }
  for (const denied of [environment.unauthenticatedContext().firestore(), account('denied2@example.invalid'),
    account('member-a@example.invalid', false), account('member-a@example.invalid', true, 'password')]) {
    await assertFails(seedSdk(denied));
    await assertFails(getDoc(sdkPlayRef(denied)));
  }
});

test('SDK now-playing validates position and limits update frequency with server timestamps', async () => {
  const db = account('member-a@example.invalid');
  const peer = account('member-b@example.invalid');
  const ref = owner => doc(owner, `observedNowPlaying/${memberA}`);
  const data = { trackUri: `spotify:track:${'a'.repeat(22)}`, title: 'Song', artist: 'Artist', album: 'Album',
    observedAt: Timestamp.now(), updatedAt: serverTimestamp(), durationMs: 60000, positionMs: 1000, playing: true };
  await assertSucceeds(setDoc(ref(db), data));
  await assertSucceeds(getDoc(ref(peer)));
  await assertFails(setDoc(ref(peer), data));
  await assertFails(updateDoc(ref(db), { positionMs: 2000, updatedAt: serverTimestamp() }));
  await environment.withSecurityRulesDisabled(async context => {
    await updateDoc(ref(context.firestore()), { updatedAt: Timestamp.fromMillis(Date.now() - 30000) });
  });
  await assertFails(setDoc(ref(db), { ...data, positionMs: 60001 }));
  await assertFails(setDoc(ref(db), { ...data, playing: 'yes' }));
  await assertSucceeds(setDoc(ref(db), { ...data, positionMs: 2000, playing: false }));
});

const publicationQuota = db => doc(db, 'lyricsPublicationQuota/global');
const publication = (db, key) => doc(db, `lyricsPublications/${key}`);
const utcDay = (offset = 0) => Timestamp.fromMillis(Math.floor(Date.now() / 86400000) * 86400000 + offset * 86400000);
function reserveLyrics(db, key, count = 1, day = utcDay(), blockedUntil = utcDay()) {
  const batch = writeBatch(db);
  batch.set(publicationQuota(db), { dayStart: day, count, lastAt: serverTimestamp(), lastKey: key, blockedUntil });
  batch.set(publication(db, key), {
    trackUri: `spotify:track:${'a'.repeat(22)}`, title: 'Song', artist: 'Artist', album: 'Album',
    durationMs: 60000, fingerprint: 'f'.repeat(64), status: 'reserved', reservedAt: serverTimestamp(),
  });
  return batch.commit();
}
async function seedPublicationQuota(count, day = utcDay(), blockedUntil = utcDay()) {
  await environment.withSecurityRulesDisabled(async context => setDoc(publicationQuota(context.firestore()), {
    dayStart: day, count, lastAt: Timestamp.fromMillis(Date.now() - 600001),
    lastKey: 'e'.repeat(64), blockedUntil,
  }));
}

test('lyrics publication requires atomic reservation and preserves immutable metadata on completion', async () => {
  const db = account('member-a@example.invalid');
  const peer = account('member-b@example.invalid');
  const key = 'a'.repeat(64);
  await assertSucceeds(reserveLyrics(db, key));
  await assertSucceeds(getDoc(publication(peer, key)));
  await assertSucceeds(updateDoc(publication(db, key), { status: 'submitted', finishedAt: serverTimestamp() }));
  for (const patch of [{ status: 'reserved' }, { title: 'tampered' }, { fingerprint: 'b'.repeat(64) },
    { finishedAt: Timestamp.fromMillis(0) }, { extra: true }]) {
    await assertFails(updateDoc(publication(db, key), patch));
  }
  await assertFails(deleteDoc(publication(db, key)));
  await assertFails(deleteDoc(publicationQuota(db)));
  await assertFails(reserveLyrics(db, key, 2));
});

test('shared lyrics quota allows the tenth reservation and rejects the eleventh or same-day reset', async () => {
  const db = account('member-a@example.invalid');
  await seedPublicationQuota(9);
  await assertSucceeds(reserveLyrics(db, 'a'.repeat(64), 10));
  await seedPublicationQuota(10);
  await assertFails(reserveLyrics(db, 'b'.repeat(64), 11));
  await assertFails(reserveLyrics(db, 'b'.repeat(64), 1));
  await seedPublicationQuota(10, utcDay(-1));
  await assertSucceeds(reserveLyrics(db, 'c'.repeat(64), 1));
});

test('simultaneous phones cannot reserve the same remaining quota twice', async () => {
  await seedPublicationQuota(9);
  const attempts = await Promise.allSettled([
    reserveLyrics(account('member-a@example.invalid'), 'a'.repeat(64), 10),
    reserveLyrics(account('member-b@example.invalid'), 'b'.repeat(64), 10),
  ]);
  assert.equal(attempts.filter(x => x.status === 'fulfilled').length, 1);
  assert.equal((await getDoc(publicationQuota(account('member-a@example.invalid')))).data().count, 10);
});

test('lyrics quota enforces spacing, Retry-After backoff and timestamp integrity', async () => {
  const db = account('member-a@example.invalid');
  await assertSucceeds(reserveLyrics(db, 'a'.repeat(64)));
  await assertFails(reserveLyrics(db, 'b'.repeat(64), 2));
  const until = Timestamp.fromMillis(Date.now() + 3600000);
  await assertSucceeds(updateDoc(publicationQuota(db), { blockedUntil: until }));
  await assertFails(updateDoc(publicationQuota(db), { blockedUntil: utcDay() }));
  await seedPublicationQuota(1, utcDay(), until);
  await assertFails(reserveLyrics(db, 'b'.repeat(64), 2, utcDay(), until));
  await seedPublicationQuota(1);
  await assertFails(updateDoc(publicationQuota(db), { count: 2, lastAt: serverTimestamp() }));
  await assertFails(reserveLyrics(db, 'b'.repeat(64), 2, utcDay(-1)));
});

test('lyrics publication metadata is restricted to verified paired Google accounts and strict schemas', async () => {
  const db = account('member-a@example.invalid');
  const key = 'a'.repeat(64);
  for (const denied of [environment.unauthenticatedContext().firestore(), account('denied2@example.invalid'),
    account('member-a@example.invalid', false), account('member-a@example.invalid', true, 'password')]) {
    await assertFails(reserveLyrics(denied, key));
    await assertFails(getDoc(publicationQuota(denied)));
    await assertFails(getDoc(publication(denied, key)));
  }
  await assertFails(setDoc(publication(db, key), {
    trackUri: `spotify:track:${'a'.repeat(22)}`, title: 'Song', artist: 'Artist', album: 'Album',
    durationMs: 60000, fingerprint: 'f'.repeat(64), status: 'reserved', reservedAt: serverTimestamp(),
  }));
  await assertSucceeds(reserveLyrics(db, key));
  for (const patch of [{ title: 'x'.repeat(201) }, { durationMs: '60000' }, { status: 'submitted' },
    { ownerUid: 'other' }, { fingerprint: 1 }, { reservedAt: Timestamp.fromMillis(0) }]) {
    await assertFails(updateDoc(publication(db, key), patch));
  }
});

let environment;
const likesPart = (db, owner, id = '000') => doc(db, `sharedLikes/${owner}/parts/${id}`);
const likesData = () => ({ revision: 'a'.repeat(36), uris: `spotify:track:${'a'.repeat(22)}` });

test('shared likes allow both verified readers and only the owner writer with strict schemas', async () => {
  const first = account('member-a@example.invalid');
  const second = account('member-b@example.invalid');
  await assertSucceeds(setDoc(likesPart(first, memberA), likesData()));
  await assertSucceeds(getDoc(likesPart(second, memberA)));
  await assertSucceeds(getDocs(collection(second, `sharedLikes/${memberA}/parts`)));
  await assertSucceeds(setDoc(likesPart(first, memberA, 'manifest'), {
    revision: 'a'.repeat(36), count: 1, updatedAt: serverTimestamp(),
  }));
  await assertFails(setDoc(likesPart(second, memberA), likesData()));
  await assertFails(deleteDoc(likesPart(second, memberA)));
  for (const db of [environment.unauthenticatedContext().firestore(), account('denied2@example.invalid'),
    account('member-a@example.invalid', false), account('member-a@example.invalid', true, 'password')]) {
    await assertFails(getDocs(collection(db, `sharedLikes/${memberA}/parts`)));
    await assertFails(setDoc(likesPart(db, memberA), likesData()));
  }
  for (const patch of [{ uris: 'invalid' }, { uris: 'x'.repeat(18500) }, { revision: 42 },
    { revision: 'x'.repeat(65) }, { admin: true }, { uris: 12 }]) {
    await assertFails(setDoc(likesPart(first, memberA, '001'), { ...likesData(), ...patch }));
    await assertFails(updateDoc(likesPart(first, memberA), patch));
  }
  await assertFails(setDoc(likesPart(first, memberA, '100'), likesData()));
  await assertFails(setDoc(likesPart(first, memberA), { revision: 'a'.repeat(36) }));
  for (const count of [-1, 101, '1']) await assertFails(setDoc(likesPart(first, memberA, 'manifest'), {
    revision: 'a'.repeat(36), count, updatedAt: serverTimestamp(),
  }));
  await assertSucceeds(deleteDoc(likesPart(first, memberA)));
});

test('two phones can exchange atomic shared-like REST snapshots and observe removals', async () => {
  const root = 'projects/demo-pudinzinho/databases/(default)/documents';
  const base = `http://127.0.0.1:8088/v1/${root}`;
  const headers = email => {
    const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
    const now = Math.floor(Date.now() / 1000);
    return { 'content-type': 'application/json', authorization: `Bearer ${encode({ alg: 'none', typ: 'JWT' })}.${encode({
      aud: 'demo-pudinzinho', iss: 'https://securetoken.google.com/demo-pudinzinho',
      sub: email, user_id: email, iat: now, exp: now + 3600, auth_time: now,
      email, email_verified: true, firebase: { sign_in_provider: 'google.com', identities: {} },
    })}.` };
  };
  const text = stringValue => ({ stringValue });
  const publish = async (id, email, uris, revision) => {
    const part = `${root}/sharedLikes/${id}/parts/000`;
    const writes = uris.length ? [{ update: { name: part, fields: {
      revision: text(revision), uris: text(uris.join('\n')),
    } } }] : [{ delete: part }];
    writes.push({ update: { name: `${root}/sharedLikes/${id}/parts/manifest`, fields: {
      revision: text(revision), count: { integerValue: uris.length ? '1' : '0' },
    } }, updateTransforms: [{ fieldPath: 'updatedAt', setToServerValue: 'REQUEST_TIME' }] });
    const result = await fetch(`${base}:commit`, { method: 'POST', headers: headers(email), body: JSON.stringify({ writes }) });
    assert.equal(result.status, 200, await result.text());
  };
  const a = `spotify:track:${'a'.repeat(22)}`;
  const b = `spotify:track:${'b'.repeat(22)}`;
  await publish(memberA, 'member-a@example.invalid', [a, b], 'first');
  await publish(memberB, 'member-b@example.invalid', [b], 'second');
  for (const [reader, owner] of [['member-a@example.invalid', memberB], ['member-b@example.invalid', memberA]]) {
    const response = await fetch(`${base}/sharedLikes/${owner}:runQuery`, {
      method: 'POST', headers: headers(reader), body: JSON.stringify({ structuredQuery: {
        from: [{ collectionId: 'parts' }], limit: 101,
      } }),
    });
    assert.equal(response.status, 200);
    assert.equal((await response.json()).filter(row => row.document).length, 2);
  }
  await publish(memberA, 'member-a@example.invalid', [], 'removed');
  const response = await fetch(`${base}/sharedLikes/${memberA}/parts/manifest`, { headers: headers('member-b@example.invalid') });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).fields.count.integerValue, '0');
  assert.equal((await fetch(`${base}/sharedLikes/${memberA}/parts/000`, { headers: headers('member-b@example.invalid') })).status, 404);
});
const memberA = 'demoaccounta';
const memberB = 'demoaccountb';
const play = () => ({
  trackUri: `spotify:track:${'a'.repeat(22)}`, title: 'Song', artistsJson: '["Artist"]',
  playedAt: Timestamp.now(), durationMs: 180000, recordedAt: Timestamp.now(),
});
const account = (email, verified = true, provider = 'google.com') => environment
  .authenticatedContext(email, { email, email_verified: verified, firebase: { sign_in_provider: provider } }).firestore();
const own = (db, id = 'a'.repeat(64)) => doc(db, `recaps/${memberA}/plays/${id}`);

before(async () => {
  environment = await initializeTestEnvironment({ projectId: 'demo-pudinzinho', firestore: {
    host: '127.0.0.1', port: 8088, rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8'),
  } });
});
after(async () => { if (environment) await environment.cleanup(); });
beforeEach(async () => {
  await environment.clearFirestore();
  await environment.withSecurityRulesDisabled(async context => {
    for (const id of [memberA, memberB]) await setDoc(doc(context.firestore(), `recaps/${id}`), { updatedAt: Timestamp.now() });
  });
});

test('only the two verified Google accounts may read; each writes its own Spotify account', async () => {
  const first = account('member-a@example.invalid');
  const second = account('member-b@example.invalid');
  await assertSucceeds(setDoc(doc(first, `recaps/${memberA}`), { updatedAt: Timestamp.now() }));
  await assertSucceeds(setDoc(own(first), play()));
  await assertSucceeds(getDoc(own(second)));
  await assertSucceeds(getDocs(query(collection(second, `recaps/${memberA}/plays`),
    where('recordedAt', '>=', Timestamp.fromMillis(Date.now() - 86400000)))));
  await assertSucceeds(setDoc(doc(second, `recaps/${memberB}/plays/${'b'.repeat(64)}`), play()));
  await assertFails(setDoc(own(second), play()));
  await assertFails(deleteDoc(own(second)));
  await assertSucceeds(deleteDoc(own(first)));
});

test('rejects outsiders, anonymous access, unverified emails, aliases and non-Google tokens', async () => {
  const denied = [environment.unauthenticatedContext().firestore(), account('denied2@example.invalid'),
    account('member-a@example.invalid', false), account('member-a@example.invalid', true, 'password'),
    account('denied1@example.invalid')];
  for (const db of denied) {
    await assertFails(getDoc(own(db)));
    await assertFails(getDocs(collection(db, `recaps/${memberA}/plays`)));
    await assertFails(setDoc(own(db), play()));
  }
});

test('validates every create/update and rejects pollution, bad types and oversized fields', async () => {
  const db = account('member-a@example.invalid');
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
  await assertFails(setDoc(doc(db, `recaps/${memberA}`), { updatedAt: 'now' }));
  await assertFails(setDoc(doc(db, 'users/uid'), { admin: true }));
});

test('rejects forged timestamps and orphaned records', async () => {
  const db = account('member-a@example.invalid');
  for (const patch of [
    { playedAt: Timestamp.fromMillis(Date.now() + 3600000) },
    { playedAt: Timestamp.fromMillis(Date.now() - 9 * 86400000) },
    { recordedAt: Timestamp.fromMillis(Date.now() - 3600000) },
  ]) await assertFails(setDoc(own(db), { ...play(), ...patch }));
  await assertSucceeds(setDoc(own(db), play()));
  await assertSucceeds(deleteDoc(doc(db, `recaps/${memberA}`)));
  await assertFails(getDoc(own(db)));
  await assertFails(setDoc(own(db, 'b'.repeat(64)), play()));
});

test('accepts batched observations and server timestamps within database rule access limits', async () => {
  const db = account('member-a@example.invalid');
  const batch = writeBatch(db);
  for (let index = 0; index < 200; index++) {
    batch.set(own(db, index.toString(16).padStart(64, '0')), { ...play(), recordedAt: serverTimestamp() });
  }
  batch.set(doc(db, `recaps/${memberA}`), { updatedAt: serverTimestamp() });
  await assertSucceeds(batch.commit());
});

test('REST commit and paginated query match the Android client contract', async () => {
  const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const token = `${encode({ alg: 'none', typ: 'JWT' })}.${encode({
    aud: 'demo-pudinzinho', iss: 'https://securetoken.google.com/demo-pudinzinho',
    sub: 'rest-fixture', user_id: 'rest-fixture', iat: now, exp: now + 3600, auth_time: now,
    email: 'member-a@example.invalid', email_verified: true,
    firebase: { sign_in_provider: 'google.com', identities: {} },
  })}.`;
  const root = 'projects/demo-pudinzinho/databases/(default)/documents';
  const base = `http://127.0.0.1:8088/v1/${root}`;
  const call = (url, body) => fetch(url, { method: 'POST',
    headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
    body: JSON.stringify(body) });
  const name = `${root}/recaps/${memberA}/plays/${'f'.repeat(64)}`;
  const result = await call(`${base}:commit`, { writes: [
    { update: { name, fields: {
      trackUri: { stringValue: `spotify:track:${'a'.repeat(22)}` }, title: { stringValue: 'REST song' },
      artistsJson: { stringValue: '["Artist"]' }, durationMs: { integerValue: '180000' },
      playedAt: { timestampValue: new Date().toISOString() },
    } }, updateTransforms: [{ fieldPath: 'recordedAt', setToServerValue: 'REQUEST_TIME' }] },
    { update: { name: `${root}/recaps/${memberA}`, fields: {} },
      updateTransforms: [{ fieldPath: 'updatedAt', setToServerValue: 'REQUEST_TIME' }] },
  ] });
  assert.equal(result.status, 200, await result.text());
  const response = await call(`${base}/recaps/${memberA}:runQuery`, { structuredQuery: {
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

test('twoSidesRounds keeps submissions private until both submit and blocks premature reveal', async () => {
  const first = account('member-a@example.invalid');
  const second = account('member-b@example.invalid');
  const outsider = account('denied2@example.invalid');
  const roundRef = db => doc(db, 'twoSidesRounds/round-1');
  const subRef = (db, id) => doc(db, `twoSidesRounds/round-1/submissions/${id}`);
  const now = Timestamp.now();
  await assertSucceeds(setDoc(roundRef(first), {
    trackUri: `spotify:track:${'a'.repeat(22)}`, trackTitle: 'No One Noticed', trackArtist: 'The Marías',
    status: 'WAITING_PARTNER', createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(setDoc(subRef(first, memberA), {
    startMs: 30000, endMs: 60000, note: 'Meu trecho', updatedAt: now,
  }));
  // Partner cannot peek before reveal and cannot force REVEALED without submitting
  await assertFails(getDoc(subRef(second, memberA)));
  await assertFails(getDoc(subRef(outsider, memberA)));
  await assertFails(updateDoc(roundRef(second), { status: 'REVEALED', updatedAt: Timestamp.now() }));
  // After second submits, both can reveal and read each other's submission
  await assertSucceeds(setDoc(subRef(second, memberB), {
    startMs: 45000, endMs: 90000, note: 'Meu também', updatedAt: Timestamp.now(),
  }));
  await assertSucceeds(updateDoc(roundRef(second), { status: 'REVEALED', updatedAt: Timestamp.now() }));
  await assertSucceeds(getDoc(subRef(second, memberA)));
  await assertSucceeds(getDoc(subRef(first, memberB)));
  await assertFails(deleteDoc(subRef(first, memberA)));
});

test('soundCapsules enforces server-time opening gate', async () => {
  const first = account('member-a@example.invalid');
  const second = account('member-b@example.invalid');
  const capRef = db => doc(db, 'soundCapsules/2026-12');
  const contribRef = (db, id) => doc(db, `soundCapsules/2026-12/contributions/${id}`);
  const now = Timestamp.now();
  const future = Timestamp.fromMillis(Date.now() + 86400000);
  await assertSucceeds(setDoc(capRef(first), { status: 'COLLECTING', updatedAt: now }));
  await assertSucceeds(setDoc(contribRef(first, memberA), {
    trackUri: `spotify:track:${'a'.repeat(22)}`, trackTitle: 'Track', trackArtist: 'Artist',
    note: 'Para o futuro', proposedOpenAt: future, updatedAt: now,
  }));
  await assertFails(getDoc(contribRef(second, memberA)));
  await assertSucceeds(updateDoc(capRef(first), {
    status: 'SEALED', agreedOpenAt: future, sealedAt: now, updatedAt: Timestamp.now(),
  }));
  await assertFails(updateDoc(capRef(second), {
    status: 'OPENED', openedAt: Timestamp.now(), updatedAt: Timestamp.now(),
  }));
});

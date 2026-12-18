import assert from 'node:assert/strict'
import test from 'node:test'

let instance = 0

function json(data, status = 200) {
  return new Response(data === null ? null : JSON.stringify(data), { status })
}

function deferred() {
  let resolve
  const promise = new Promise((done) => { resolve = done })
  return { promise, resolve }
}

/** Every fixture uses an isolated composable instance and a fully mocked fetch. */
async function fixture(t, { signedIn = false } = {}) {
  const state = {
    signedIn,
    account: { id: 1, username: 'student', role: 'USER' },
    ownItems: [{ id: 1, type: 'FOUND', title: 'My keys', status: 'OPEN' }],
    publicItems: [{ id: 2, type: 'FOUND', title: 'Blue bag', status: 'OPEN' }],
    ownClaims: [{ id: 8, itemId: 2, status: 'APPROVED', proofText: 'Private bag detail', claimantConfirmed: false }],
    ownerClaims: [{ id: 7, itemId: 1, status: 'PENDING', proofText: 'Private key detail', ownerConfirmed: false }],
    calls: [],
    writes: [],
    csrfCount: 0,
    usedTokens: new Set(),
    intercept: null,
  }

  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.ok(url.startsWith('/api/v1/'), 'all calls must stay within the API base path')
    assert.equal(options.credentials, 'same-origin')
    assert.equal(options.cache, 'no-store')
    assert.equal(options.headers.Accept, 'application/json')
    const path = url.slice('/api/v1'.length)
    const call = { path, ...options }
    state.calls.push(call)
    if (options.method === 'POST') {
      const token = options.headers['X-CSRF']
      assert.equal(token, `token-${state.csrfCount}`)
      assert.ok(!state.usedTokens.has(token), 'each mutation must fetch a fresh CSRF token')
      state.usedTokens.add(token)
      state.writes.push(call)
    }
    const intercepted = await state.intercept?.(call)
    if (intercepted !== undefined) return intercepted

    if (path === '/auth/csrf') {
      return json({ headerName: 'X-CSRF', token: `token-${++state.csrfCount}` })
    }
    if (path === '/auth/register') return json(state.account, 201)
    if (path === '/auth/login') {
      state.signedIn = true
      return json({ status: 'authenticated' })
    }
    if (path === '/auth/logout') {
      state.signedIn = false
      return json(null, 204)
    }
    if (path === '/auth/me') return state.signedIn ? json(state.account) : json({}, 401)
    if (path === '/items' && options.method === 'GET') return json(state.publicItems)
    if (!state.signedIn && (path.endsWith('/mine') || options.method === 'POST')) return json({}, 401)
    if (path === '/items/mine') return json(state.ownItems)
    if (path === '/claims/mine') return json(state.ownClaims)
    if (path === '/items' && options.method === 'POST') {
      const item = { ...JSON.parse(options.body), id: 3, status: 'OPEN' }
      state.ownItems.push(item)
      state.publicItems.push(item)
      return json(item, 201)
    }
    if (path === '/items/2/claims' && options.method === 'POST') {
      const claim = { ...JSON.parse(options.body), id: 9, itemId: 2, status: 'PENDING' }
      state.ownClaims.push(claim)
      return json(claim, 201)
    }
    if (path === '/items/1/claims' && options.method === 'GET') return json(state.ownerClaims)
    if (path === '/claims/7/decision') {
      const { approve } = JSON.parse(options.body)
      state.ownerClaims[0].status = approve ? 'APPROVED' : 'REJECTED'
      if (approve) state.ownItems[0].status = 'IN_PROGRESS'
      return json(state.ownerClaims[0])
    }
    if (path === '/claims/7/confirm') {
      state.ownerClaims[0].ownerConfirmed = true
      return json(state.ownerClaims[0])
    }
    if (path === '/claims/8/confirm') {
      state.ownClaims[0].claimantConfirmed = true
      return json(state.ownClaims[0])
    }
    if (path === '/items/1/close') {
      state.ownItems[0].status = 'CLOSED'
      return json(null, 204)
    }
    if (path === '/items/2') return json(state.publicItems[0])
    return json({}, 404)
  })

  // Query parameters bypass the module cache, isolating singleton state per test.
  const moduleUrl = new URL('../src/composables/usePlatform.js', import.meta.url)
  moduleUrl.searchParams.set('test', String(++instance))
  const { usePlatform } = await import(moduleUrl.href)
  return { platform: usePlatform(), state, usePlatform }
}

const credentials = {
  username: ' student ', password: 'long-password', displayName: ' Student ', email: ' ',
}
const draft = { type: 'FOUND', title: 'New item', description: 'A public detail', category: 'Other', location: 'Library', occurredAt: '' }

function assertPrivateCleared(platform) {
  assert.equal(platform.account.value, null)
  assert.deepEqual(platform.myItems.value, [])
  assert.deepEqual(platform.myClaims.value, [])
  assert.equal(platform.selectedReviewItem.value, null)
  assert.deepEqual(platform.reviewClaims.value, [])
  assert.equal(platform.reviewLoading.value, false)
  assert.equal(platform.mineIds.value.size, 0)
}

test('platform API and session regression', { concurrency: false, timeout: 10000 }, async (t) => {
  // Await each subtest because fetch is global. No real network is used.
  await t.test('anonymous initialization is shared and auth/me 401 is normal', async (t) => {
    const { platform: p, usePlatform, state } = await fixture(t)
    assert.equal(usePlatform(), p)
    const first = p.initialize()
    assert.equal(p.initializing.value, true)
    assert.equal(p.loading.value, true)
    assert.equal(p.initialize(), first)
    await first
    assertPrivateCleared(p)
    assert.equal(p.error.value, '')
    assert.equal(p.loading.value, false)
    assert.equal(p.initializing.value, false)
    assert.equal(p.items.value.length, 1)
    assert.equal(state.calls.filter(({ path }) => path === '/auth/me').length, 1)
  })

  await t.test('registration and login use separate fresh CSRF tokens and form login', async (t) => {
    const { platform: p, state } = await fixture(t)
    const account = await p.login(credentials, true)
    assert.equal(account.username, 'student')
    assert.deepEqual(state.calls.slice(0, 4).map(({ path }) => path), [
      '/auth/csrf', '/auth/register', '/auth/csrf', '/auth/login',
    ])
    const [registration, login] = state.writes
    assert.equal(registration.headers['Content-Type'], 'application/json')
    assert.deepEqual(JSON.parse(registration.body), {
      username: 'student', password: 'long-password', displayName: 'Student', email: null,
    })
    assert.equal(login.headers['Content-Type'], 'application/x-www-form-urlencoded')
    assert.ok(login.body instanceof URLSearchParams)
    assert.equal(login.body.get('username'), 'student')
    assert.equal(login.body.get('password'), credentials.password)
    assert.notEqual(registration.headers['X-CSRF'], login.headers['X-CSRF'])
    assert.equal(state.csrfCount, 2)
    assert.equal(p.myItems.value.length, 1)
    assert.equal(p.myClaims.value.length, 1)
    assert.ok(p.mineIds.value.has(1))
    assert.equal(p.pending.value, '')
    assert.equal(p.error.value, '')
  })

  await t.test('publishing returns the entity and refreshes public and private lists', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    const published = await p.publish(draft)
    assert.equal(published.id, 3)
    assert.equal(published.occurredAt, null)
    assert.equal(state.writes.length, 1)
    assert.equal(state.csrfCount, 1)
    assert.equal(p.items.value.find(({ id }) => id === published.id)?.title, draft.title)
    assert.ok(p.mineIds.value.has(published.id))
    assert.equal(p.notice.value, '信息已发布')
    assert.equal(p.error.value, '')
    assert.equal(p.pending.value, '')
  })

  await t.test('a successful write still returns when list refresh fails and retry clears the error', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    state.intercept = ({ path, method }) => {
      if (path === '/items' && method === 'GET') throw new TypeError('offline')
    }
    const published = await p.publish(draft)
    assert.equal(published.id, 3)
    assert.equal(state.writes.length, 1, 'follow-up read failure must not retry the POST')
    assert.equal(p.notice.value, '信息已发布')
    assert.match(p.error.value, /信息已发布.*刷新失败/)
    assert.equal(p.account.value.username, 'student')
    assert.equal(p.pending.value, '')
    assert.equal(p.loading.value, false)
    state.intercept = null
    await p.refresh()
    assert.equal(p.error.value, '')
    assert.ok(p.items.value.some(({ id }) => id === published.id))
    assert.equal(state.writes.length, 1)
  })

  await t.test('claim, review, decision, both handover roles and close keep their state in sync', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    const submitted = await p.claim(state.publicItems[0], '  A hidden mark  ')
    assert.equal(submitted.proofText, 'A hidden mark')
    assert.ok(p.myClaims.value.some(({ id }) => id === submitted.id))
    const reviewed = await p.review(state.ownItems[0])
    assert.equal(reviewed[0].proofText, 'Private key detail')
    assert.equal(p.selectedReviewItem.value.id, 1)
    const decision = await p.decide(reviewed[0], state.ownItems[0], true)
    assert.equal(decision.status, 'APPROVED')
    assert.equal(p.reviewClaims.value[0].status, 'APPROVED')
    const ownerConfirmation = await p.confirm(decision, state.ownItems[0])
    assert.equal(ownerConfirmation.ownerConfirmed, true)
    assert.equal(p.reviewClaims.value[0].ownerConfirmed, true)
    const claimantConfirmation = await p.confirm(state.ownClaims[0])
    assert.equal(claimantConfirmation.claimantConfirmed, true)
    assert.equal(p.myClaims.value[0].claimantConfirmed, true)
    assert.equal(await p.close(state.ownItems[0]), true)
    assert.equal(p.myItems.value[0].status, 'CLOSED')
    assert.equal(state.csrfCount, state.writes.length)
    assert.equal(state.usedTokens.size, state.writes.length)
    assert.equal(p.pending.value, '')
  })

  await t.test('a protected 401 rejects the failed write and clears all private state', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    await p.review(state.ownItems[0])
    state.intercept = ({ path, method }) => {
      if (path === '/items' && method === 'POST') return json({}, 401)
    }
    await assert.rejects(p.publish(draft), /登录状态已失效/)
    assertPrivateCleared(p)
    assert.equal(p.notice.value, '')
    assert.match(p.error.value, /登录状态已失效/)
    assert.equal(p.pending.value, '')
  })

  await t.test('private-list 401 after a successful write keeps success and clears private state', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    await p.review(state.ownItems[0])
    state.intercept = ({ path }) => path === '/claims/mine' ? json({}, 401) : undefined
    const published = await p.publish(draft)
    assert.equal(published.id, 3)
    assertPrivateCleared(p)
    assert.equal(p.notice.value, '信息已发布')
    assert.match(p.error.value, /信息已发布.*登录状态已失效/)
    assert.equal(state.writes.length, 1)
  })

  await t.test('auth/me 401 after a successful write is reported without rejecting the write', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    state.intercept = ({ path }) => path === '/auth/me' ? json({}, 401) : undefined
    assert.equal((await p.publish(draft)).id, 3)
    assertPrivateCleared(p)
    assert.equal(p.notice.value, '信息已发布')
    assert.match(p.error.value, /信息已发布.*登录状态已失效/)
  })

  await t.test('network failures in account reads and logout preserve the current session', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    await p.review(state.ownItems[0])
    state.intercept = ({ path }) => {
      if (path === '/auth/me') throw new TypeError('offline')
    }
    await assert.rejects(p.refresh(), /网络连接失败/)
    assert.equal(p.account.value.username, 'student')
    assert.equal(p.myItems.value.length, 1)
    assert.equal(p.myClaims.value[0].proofText, 'Private bag detail')
    state.intercept = ({ path }) => {
      if (path === '/auth/logout') throw new TypeError('offline')
    }
    await assert.rejects(p.logout(), /网络连接失败/)
    assert.equal(state.signedIn, true)
    assert.equal(p.account.value.username, 'student')
    assert.equal(p.myItems.value.length, 1)
    assert.equal(p.myClaims.value.length, 1)
    assert.equal(p.selectedReviewItem.value.id, 1)
    assert.equal(p.reviewClaims.value.length, 1)
    assert.equal(p.pending.value, '')
    assert.match(p.error.value, /网络连接失败/)
  })

  await t.test('private responses that finish after logout cannot restore private state', async (t) => {
    const { platform: p, state } = await fixture(t, { signedIn: true })
    await p.refresh()
    await p.review(state.ownItems[0])
    const mineStarted = deferred()
    const reviewStarted = deferred()
    const mineReply = deferred()
    const reviewReply = deferred()
    state.intercept = async ({ path }) => {
      if (path === '/items/mine') {
        mineStarted.resolve()
        return mineReply.promise
      }
      if (path === '/items/1/claims') {
        reviewStarted.resolve()
        return reviewReply.promise
      }
    }
    const oldRefresh = p.refresh()
    const oldReview = p.review(state.ownItems[0])
    const reviewRejected = assert.rejects(oldReview, /会话已变化/)
    await Promise.all([mineStarted.promise, reviewStarted.promise])
    assert.equal(await p.logout(), true)
    assertPrivateCleared(p)
    mineReply.resolve(json([{ id: 999, title: 'Stale private item' }]))
    reviewReply.resolve(json([{ id: 999, proofText: 'Stale private proof' }]))
    await Promise.all([oldRefresh, reviewRejected])
    assertPrivateCleared(p)
    assert.equal(p.notice.value, '已退出登录')
    assert.equal(p.error.value, '')
  })

  await t.test('failed initialization clears loading flags and can be retried', async (t) => {
    const { platform: p, state } = await fixture(t)
    state.intercept = ({ path }) => {
      if (path === '/items') throw new TypeError('offline')
    }
    await assert.rejects(p.initialize(), /网络连接失败/)
    assert.equal(p.loading.value, false)
    assert.equal(p.initializing.value, false)
    assert.match(p.error.value, /网络连接失败/)
    state.intercept = null
    await p.initialize()
    assert.equal(p.items.value.length, 1)
    assert.equal(p.error.value, '')
  })

  await t.test('detail lookup returns the entity and reports a clear 404 error', async (t) => {
    const { platform: p } = await fixture(t)
    assert.equal((await p.getItem(2)).title, 'Blue bag')
    await assert.rejects(p.getItem(999), /物品信息不存在或已被移除/)
    assert.match(p.error.value, /不存在/)
  })
})

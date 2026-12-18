<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import {
  account, active, board, error, filters, labels, latest, loading, motionOff, palette,
  picture, piece, recordEvent, records, refresh, resetBoard, visible,
} from "./store.js";

const router = useRouter();
const stage = ref(), wall = ref(), offset = ref(0), held = ref(false), wallVisible = ref(false);
const types = ["ALL", "FOUND", "LOST"];
const count = computed(() => latest.value.length);
const index = computed(() => latest.value.indexOf(active.value));

const slots = computed(() => {
  const n = count.value;
  if (!n) return [];
  // Keep neighbours visible on the arc while leaving the DOM node stable.
  const start = -Math.min(2, Math.floor((n - 1) / 2));
  return Array.from({ length: Math.min(5, n) }, (_, i) => {
    const pos = start + i;
    return { item: latest.value[(index.value + pos + n) % n], pos };
  });
});

function select(i) {
  if (count.value) board.id = latest.value[(i + count.value) % count.value].id;
}
function step(direction) { select(index.value + direction); }
function key(e) {
  if (e.altKey || e.metaKey || e.ctrlKey || e.target.closest?.("input,select,textarea")) return;
  if (["ArrowLeft", "ArrowRight"].includes(e.key)) {
    e.preventDefault();
    step(e.key === "ArrowLeft" ? -1 : 1);
  }
}
function open(item) {
  board.id = item.id;
  router.push("/items/" + item.id);
}
function scrollToWall() {
  wall.value?.scrollIntoView({ behavior: motionOff() ? "auto" : "smooth", block: "start" });
}
function posterStyle(item) {
  return { "--accent": palette[item.art] || "#c3ccff" };
}
function posterNumber(i) { return String(i + 1).padStart(2, "0"); }

let revealObserver;
let searchTimer;
onMounted(() => {
  window.addEventListener("keydown", key);
  document.documentElement.classList.add("archive-scroll");
  if (motionOff() || !("IntersectionObserver" in window)) {
    wallVisible.value = true;
    return;
  }
  revealObserver = new IntersectionObserver((entries) => {
    wallVisible.value = entries.some((entry) => entry.isIntersecting);
  }, { rootMargin: "0px 0px -5% 0px", threshold: 0 });
  revealObserver.observe(wall.value);
});
onUnmounted(() => {
  window.removeEventListener("keydown", key);
  revealObserver?.disconnect();
  document.documentElement.classList.remove("archive-scroll");
  clearTimeout(searchTimer);
});
watch(() => filters.query, (query) => {
  clearTimeout(searchTimer);
  const value = query.trim();
  if (!account.value || value.length < 2) return;
  searchTimer = setTimeout(() => recordEvent("SEARCH", { query: value }), 700);
});

let pointer, start, began, suppressClick = false, lastWheel = -Infinity;
function down(e) {
  if (e.button !== 0 || !e.isPrimary) return;
  suppressClick = false;
  if (count.value < 2) return;
  pointer = e.pointerId;
  start = e.clientX;
  began = e.timeStamp;
}
function drag(e) {
  if (pointer !== e.pointerId) return;
  const dx = e.clientX - start;
  if (!held.value && Math.abs(dx) < 7) return;
  if (!held.value) stage.value.setPointerCapture(pointer);
  held.value = true;
  suppressClick = true;
  const width = stage.value.offsetWidth;
  const spacing = width * (width <= 760 ? .43 : width <= 980 ? .31 : .25);
  offset.value = Math.max(-1, Math.min(1, dx / Math.max(spacing, 1)));
}
function position(pos) {
  const distance = Math.abs(pos + offset.value);
  return {
    "--pos": pos,
    "--distance": Math.min(1, distance),
    "--edge": Math.max(0, Math.min(distance - 1, 1)),
    zIndex: Math.round(100 - distance * 20),
  };
}
function end(e) {
  if (e.pointerId !== pointer) return;
  if (held.value && e.type === "pointerup") {
    const dx = e.clientX - start;
    const velocity = Math.abs(dx) / Math.max(1, e.timeStamp - began);
    if (Math.abs(offset.value) > .28 || velocity > .48) step(dx > 0 ? -1 : 1);
  }
  held.value = false;
  pointer = undefined;
  offset.value = 0;
}
function choose(e, item, pos) {
  if (suppressClick && e.detail) { suppressClick = false; return; }
  if (pos) board.id = item.id;
  else open(item);
}
function wheel(e) {
  // Vertical wheel input remains available for scrolling down to the poster wall.
  if (Math.abs(e.deltaX) <= Math.abs(e.deltaY) || e.ctrlKey || count.value < 2) return;
  e.preventDefault();
  if (e.timeStamp - lastWheel < 370 || Math.abs(e.deltaX) < 12) return;
  lastWheel = e.timeStamp;
  step(Math.sign(e.deltaX));
}
function tilt(e) {
  if (e.pointerType !== "mouse" || held.value || motionOff()) return;
  const el = e.currentTarget;
  const rect = el.getBoundingClientRect();
  el.style.setProperty("--rx", ((.5 - (e.clientY - rect.y) / rect.height) * 21) + "deg");
  el.style.setProperty("--ry", (((e.clientX - rect.x) / rect.width - .5) * 30) + "deg");
}
function neutral(e) {
  e.currentTarget.style.removeProperty("--rx");
  e.currentTarget.style.removeProperty("--ry");
}
</script>

<template>
  <section class="board archive" aria-label="校园失物招领">
    <section class="latest-section" aria-labelledby="latest-title">
      <div class="latest-head">
        <div class="latest-heading">
          <span class="latest-dot" aria-hidden="true"></span>
          <h1 id="latest-title">最新发布</h1>
        </div>
        <span v-if="count" class="latest-counter">{{ String(index + 1).padStart(2, "0") }} / {{ String(count).padStart(2, "0") }}</span>
      </div>

      <div v-if="loading" class="empty" role="status"><h2>正在读取物品…</h2></div>
      <div v-else-if="error && !records.length" class="empty" role="alert">
        <h2>暂时无法读取信息</h2><p>{{ error }}</p><button class="pill light" @click="refresh">重新加载</button>
      </div>
      <div v-else-if="!count" class="empty">
        <img src="/objects/empty.png" alt=""><h2>还没有发布物品</h2>
        <div class="actions"><RouterLink to="/lost" class="pill lost">发布寻物</RouterLink><RouterLink to="/found" class="pill found">发布招领</RouterLink></div>
      </div>
      <template v-else>
        <div class="scene">
          <div class="ground" aria-hidden="true"></div>
          <div ref="stage" class="track" :class="{ held }" :style="{ '--drag': offset }" @pointerdown="down"
            @pointermove="drag" @pointerup="end" @pointercancel="end" @lostpointercapture.self="end" @pointerleave="!held && end($event)" @wheel="wheel">
            <button v-for="{ item, pos } in slots" :key="item.id" class="object" :class="{ selected: !pos, far: Math.abs(pos) === 2 }"
              :style="position(pos)"
              :aria-label="(pos ? '选中' : '查看') + labels[item.type] + ' · ' + item.title" :aria-current="!pos || undefined"
              @pointermove="tilt" @pointerleave="neutral" @click="choose($event, item, pos)">
              <span class="model"><img :src="picture(item)" :style="piece(item)" alt="" draggable="false" :class="{ photo: item.photo }"></span>
              <span v-if="pos" class="side-label"><span :class="item.type">{{ labels[item.type] }}</span>{{ item.title }}<small>{{ item.location }}</small></span>
            </button>
          </div>
          <div class="caption">
            <button class="circle" aria-label="上一件" :disabled="count < 2" @click="step(-1)"><Icon name="arrow-left" :size="26"/></button>
            <div class="summary" aria-live="polite" aria-atomic="true">
              <RouterLink :key="active.id" :to="'/items/' + active.id">
                <span class="tag" :class="active.type">{{ labels[active.type] }}</span>
                <strong>{{ active.title }}<Icon name="arrow-right" :size="29"/></strong>
                <span class="facts"><Icon name="pin" :size="16"/>{{ active.location }}<time>{{ active.time }}</time></span>
              </RouterLink>
            </div>
            <button class="circle" aria-label="下一件" :disabled="count < 2" @click="step(1)"><Icon name="arrow-right" :size="26"/></button>
          </div>
        </div>
        <button class="scroll-cue" type="button" @click="scrollToWall">
          <span>向下滚动 · 查看全部 {{ records.length }} 件物品</span>
          <span class="scroll-arrow"><Icon name="chevron-down" :size="18"/></span>
        </button>
      </template>
    </section>

    <section ref="wall" class="poster-wall" :class="{ 'is-visible': wallVisible }" aria-labelledby="poster-title">
      <div class="wall-heading">
        <div class="wall-title-copy">
          <h2 id="poster-title">失物招领大厅</h2>
        </div>
        <div class="wall-tools">
          <div class="wall-tabs" role="group" aria-label="信息类型" :style="{ '--tab': types.indexOf(filters.type) }">
            <button v-for="type in types" :key="type" :aria-pressed="filters.type === type" @click="filters.type = type">{{ labels[type] }}</button>
          </div>
          <label class="search wall-search">
            <Icon name="search" :size="19"/>
            <input type="search" v-model="filters.query" placeholder="搜索物品、地点或特征" aria-label="搜索失物招领物品"/>
          </label>
        </div>
      </div>

      <div class="wall-meta">
        <span>共 {{ visible.length }} 件物品</span>
        <span v-if="filters.query">正在搜索「{{ filters.query }}」</span>
        <button v-if="filters.query || filters.type !== 'ALL'" type="button" @click="resetBoard()">清除筛选</button>
      </div>

      <div v-if="loading" class="wall-empty" role="status"><h3>正在贴上海报…</h3></div>
      <div v-else-if="!visible.length" class="wall-empty">
        <img src="/objects/empty.png" alt="">
        <h3>{{ records.length ? "没有找到相关的物品" : "失物招领大厅还是空的" }}</h3>
        <p>{{ records.length ? "换个关键词，或者看看其他类型。" : "发布第一条寻物或招领信息吧。" }}</p>
        <button v-if="records.length" type="button" class="pill dark" @click="resetBoard()">查看全部物品</button>
        <RouterLink v-else to="/found" class="pill dark">发布招领</RouterLink>
      </div>
      <div v-else class="poster-grid">
        <RouterLink v-for="(item, i) in visible" :key="item.id" class="poster-card" :style="posterStyle(item)" :to="'/items/' + item.id">
          <span class="poster-tape" aria-hidden="true"></span>
          <div class="poster-top">
            <span class="tag" :class="item.type">{{ labels[item.type] }}</span>
            <span class="poster-number">NO.{{ posterNumber(i) }}</span>
          </div>
          <div class="poster-art" :class="{ photo: item.photo }">
            <span class="poster-blob" aria-hidden="true"></span>
            <img :src="picture(item)" :alt="item.title" :class="{ photo: item.photo }">
          </div>
          <div class="poster-copy">
            <h3>{{ item.title }}</h3>
            <p v-if="item.description">{{ item.description }}</p>
            <div class="poster-meta">
              <span><Icon name="pin" :size="15"/>{{ item.location }}</span>
              <time>{{ item.time }}</time>
            </div>
            <span class="poster-link">看看这件物品 <Icon name="arrow-right" :size="18"/></span>
          </div>
        </RouterLink>
      </div>
    </section>
  </section>
</template>

<style scoped>
.board {
  display: block;
  height: auto;
  min-height: calc(100svh - var(--bar));
  overflow: visible;
}
.latest-section {
  min-height: calc(100svh - var(--bar));
  display: grid;
  grid-template-rows: auto minmax(430px, 1fr) auto;
  padding: 6px 0 22px;
}
.latest-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 0 var(--gutter);
  position: relative;
  z-index: 8;
}
.latest-heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.latest-heading h1 {
  margin: 0;
  font-size: clamp(17px, 1.55vw, 23px);
  line-height: 1;
  font-weight: 900;
  letter-spacing: -.04em;
  white-space: nowrap;
}
.latest-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: #b20a56;
  box-shadow: 0 0 0 5px #b20a5620;
  animation: pulse 1.7s ease-in-out infinite;
}
.latest-counter {
  flex: none;
  font: 900 14px/1 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: .08em;
  color: #514357;
  padding: 9px 14px;
  background: #fffdf58c;
  border-radius: 999px;
}
.latest-section .scene {
  min-height: 0;
  height: clamp(440px, 61svh, 610px);
  padding-bottom: 6px;
}
.scroll-cue {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 9px;
  justify-self: center;
  color: #3f3347;
  font-size: 14px;
  font-weight: 800;
  padding: 10px 18px 8px;
  border-radius: 999px;
  transition: background .22s, translate .22s var(--ease);
}
.scroll-cue:hover {
  background: #fffdf58f;
  translate: 0 2px;
}
.scroll-arrow {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  color: white;
  background: var(--ink);
}
.scroll-arrow svg { animation: cue 1.8s ease-in-out infinite; }
.scroll-cue:hover .scroll-arrow svg { animation: bounce 1s var(--ease) infinite; }

/* Poster wall: the same bright, tactile language, laid out as pasted-up sheets. */
.poster-wall {
  position: relative;
  margin-top: clamp(24px, 4vw, 56px);
  translate: 0 0;
  padding: clamp(42px, 5vw, 76px) var(--gutter) clamp(54px, 7vw, 100px);
  border-radius: clamp(34px, 5vw, 72px) clamp(34px, 5vw, 72px) 0 0;
  background:
    radial-gradient(circle at 8% 9%, #ffc1dd 0 9%, transparent 9.3%),
    radial-gradient(circle at 92% 5%, #9ce7d3 0 12%, transparent 12.3%),
    radial-gradient(circle at 82% 46%, #b9c9ff 0 8%, transparent 8.3%),
    linear-gradient(152deg, #ffdb68 0%, #fff2c8 46%, #ffd1df 100%);
  box-shadow: 0 -24px 60px #35204116;
  isolation: isolate;
  overflow: hidden;
  transition: translate .95s var(--ease);
}
.poster-wall:not(.is-visible) { translate: 0 30px; }
.poster-wall::before {
  content: "";
  position: absolute;
  inset: 0;
  z-index: -1;
  opacity: .28;
  background-image: radial-gradient(#201a3021 .8px, transparent .8px);
  background-size: 11px 11px;
  mask-image: linear-gradient(to bottom, black, transparent 75%);
  pointer-events: none;
}
.wall-heading {
  width: min(1280px, 100%);
  margin-inline: auto;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 28px;
}
.wall-title-copy h2 {
  font: 1000 clamp(46px, 7vw, 112px)/.9 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: -.075em;
  color: var(--ink);
  transform: rotate(-1.5deg);
  transform-origin: left bottom;
  transition: opacity .5s var(--ease), transform .88s var(--spring);
}
.poster-wall:not(.is-visible) .wall-title-copy h2 {
  opacity: 0;
  transform: translateY(42px) scale(.92) rotate(-5deg);
}
.wall-tools {
  width: min(100%, 540px);
  display: grid;
  justify-items: end;
  gap: 13px;
  transition: opacity .56s .12s var(--ease), transform .74s .12s var(--spring);
}
.poster-wall:not(.is-visible) .wall-tools {
  opacity: 0;
  transform: translateY(24px) scale(.96);
}
.wall-tabs {
  display: flex;
  position: relative;
  isolation: isolate;
  padding: 4px;
  border-radius: 999px;
  background: #fffdf576;
  box-shadow: 0 10px 24px #4b2e4b0d;
}
.wall-tabs::before {
  content: "";
  position: absolute;
  inset: 4px auto 4px 4px;
  width: calc((100% - 8px) / 3);
  border-radius: inherit;
  background: var(--ink);
  transform: translateX(calc(var(--tab) * 100%));
  transition: transform .36s var(--spring);
  z-index: -1;
}
.wall-tabs button {
  width: clamp(68px, 5.6vw, 96px);
  height: 38px;
  border-radius: 999px;
  font-weight: 800;
  transition: color .2s;
}
.wall-tabs [aria-pressed="true"] { color: white; }
.wall-search {
  grid-column: auto;
  grid-row: auto;
  width: 100%;
  height: 48px;
  background: #fffdf5eb;
  box-shadow: 0 12px 30px #4b2e4b10;
}
.wall-meta {
  width: min(1280px, 100%);
  margin: 34px auto 0;
  padding: 14px 2px;
  display: flex;
  align-items: center;
  gap: 12px;
  color: #554657;
  font-size: 13px;
  border-block: 1px solid #4f35502b;
  transition: opacity .52s .2s var(--ease), transform .7s .2s var(--spring);
}
.poster-wall:not(.is-visible) .wall-meta {
  opacity: 0;
  transform: translateY(18px);
}
.wall-meta button {
  margin-left: auto;
  font-weight: 800;
  text-decoration: underline;
  text-underline-offset: 4px;
}
.poster-grid {
  width: min(1280px, 100%);
  margin: 34px auto 0;
  columns: 4 240px;
  column-gap: clamp(20px, 2.6vw, 38px);
}
.poster-card {
  --tilt: -.8deg;
  --art-height: 230px;
  break-inside: avoid;
  position: relative;
  display: block;
  margin: 0 0 clamp(28px, 3.2vw, 46px);
  padding: 17px 17px 20px;
  color: var(--ink);
  background: var(--milk);
  border-radius: 5px 5px 25px 5px;
  transform: rotate(var(--tilt));
  box-shadow: 7px 8px 0 #201a3011, 0 22px 38px #46284622;
  opacity: 1;
  translate: 0 0;
  scale: 1;
  transition:
    transform .34s var(--spring),
    box-shadow .34s var(--ease),
    opacity .46s var(--ease),
    translate .78s var(--spring),
    scale .78s var(--spring);
}
.poster-wall:not(.is-visible) .poster-card {
  opacity: 0;
  translate: 0 56px;
  scale: .94;
  pointer-events: none;
  transition-duration: .34s, .34s, .34s, .56s, .56s;
}
.poster-wall.is-visible .poster-card {
  opacity: 1;
  translate: 0 0;
  scale: 1;
}
.poster-card:nth-child(4n + 2) { --tilt: 1.1deg; --art-height: 285px; }
.poster-card:nth-child(4n + 3) { --tilt: -1.5deg; --art-height: 255px; background: #fffaf0; }
.poster-card:nth-child(4n + 4) { --tilt: 1.35deg; --art-height: 210px; background: #fffef8; }
.poster-card:hover,
.poster-card:focus-visible {
  z-index: 3;
  transform: rotate(0deg) translateY(-8px);
  box-shadow: 10px 14px 0 #201a3017, 0 32px 50px #46284635;
}
.poster-tape {
  position: absolute;
  z-index: 4;
  top: -12px;
  left: 50%;
  width: 86px;
  height: 28px;
  transform: translateX(-50%) rotate(-3deg);
  background: #ffe18bcc;
  box-shadow: 0 1px 2px #3c2a3014;
  clip-path: polygon(3% 8%, 98% 0, 100% 88%, 1% 100%);
}
.poster-card:nth-child(even) .poster-tape {
  background: #97e5d1cc;
  transform: translateX(-50%) rotate(4deg);
}
.poster-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.poster-number {
  font: 900 12px/1 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: .08em;
  color: #6c5a6e;
}
.poster-art {
  position: relative;
  height: var(--art-height);
  display: grid;
  place-items: center;
  overflow: hidden;
  border-radius: 22px 22px 42px 22px;
  background: var(--accent);
  isolation: isolate;
}
.poster-blob {
  position: absolute;
  width: 78%;
  aspect-ratio: 1;
  border-radius: 46% 54% 55% 45% / 47% 42% 58% 53%;
  background: #fffdf58c;
  transform: rotate(-14deg);
  z-index: -1;
}
.poster-art::after {
  content: "";
  position: absolute;
  right: -18px;
  bottom: -24px;
  width: 96px;
  height: 96px;
  border: 2px solid #201a3024;
  border-radius: 50%;
}
.poster-art img {
  width: 78%;
  height: 78%;
  object-fit: contain;
  filter: drop-shadow(0 18px 12px #30203d30);
  transform: rotate(-7deg);
  transition: transform .42s var(--spring);
}
.poster-art img.photo {
  width: 88%;
  height: 88%;
  object-fit: cover;
  border-radius: 20px;
  transform: rotate(1deg);
}
.poster-card:hover .poster-art img { transform: rotate(2deg) scale(1.04); }
.poster-art.photo { background: var(--ink); }
.poster-art.photo .poster-blob { display: none; }
.poster-copy { padding-top: 18px; }
.poster-copy h3 {
  font-size: clamp(24px, 2.15vw, 34px);
  line-height: 1.12;
  font-weight: 950;
  letter-spacing: -.055em;
  overflow-wrap: anywhere;
}
.poster-copy > p {
  margin-top: 11px;
  color: #554a58;
  font-weight: 500;
  font-size: 14px;
  line-height: 1.65;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.poster-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  margin-top: 15px;
  padding-top: 12px;
  border-top: 1px dashed #34233c55;
  color: #594c5d;
  font-size: 13px;
  font-weight: 600;
}
.poster-meta span {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  overflow-wrap: anywhere;
}
.poster-meta time { margin-left: auto; }
.poster-link {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  margin-top: 17px;
  padding: 9px 14px;
  border-radius: 999px;
  background: var(--ink);
  color: white;
  font-size: 13px;
  font-weight: 800;
}
.poster-link svg { transition: transform .3s var(--spring); }
.poster-card:hover .poster-link svg { transform: translateX(4px) rotate(-8deg); }
.wall-empty {
  width: min(520px, 100%);
  margin: 48px auto 0;
  display: grid;
  justify-items: center;
  gap: 15px;
  padding: 44px 30px;
  text-align: center;
  border-radius: 32px;
  background: #fffdf5d9;
  box-shadow: 0 18px 40px #4b2e4b14;
  transition: opacity .55s .15s var(--ease), transform .75s .15s var(--spring);
}
.poster-wall:not(.is-visible) .wall-empty {
  opacity: 0;
  transform: translateY(28px) scale(.97);
}
.wall-empty img { width: 94px; }
.wall-empty h3 { font-size: 25px; font-weight: 900; letter-spacing: -.04em; }
.wall-empty p { color: #6d5d6e; font-size: 14px; }
@keyframes pulse { 50% { transform: scale(1.2); box-shadow: 0 0 0 8px #b20a560d; } }
@keyframes bounce { 50% { transform: translateY(3px); } }
@keyframes cue { 50% { transform: translateY(3px); } }
@media (max-width: 980px) {
  .wall-heading { align-items: flex-start; flex-direction: column; }
  .wall-tools { width: 100%; justify-items: stretch; grid-template-columns: auto minmax(0, 1fr); align-items: center; }
  .poster-grid { columns: 3 220px; }
}
@media (max-width: 760px) {
  .latest-section { grid-template-rows: auto minmax(390px, 1fr) auto; padding-bottom: 14px; }
  .latest-section .scene { height: clamp(390px, 61svh, 520px); }
  .scroll-cue { font-size: 13px; padding-inline: 10px; }
  .poster-wall { margin-top: 18px; padding-top: 44px; }
  .wall-heading { gap: 24px; }
  .wall-title-copy h2 { font-size: clamp(42px, 11.5vw, 58px); }
  .wall-tools { grid-template-columns: 1fr; }
  .wall-tabs { justify-self: start; width: min(100%, 270px); }
  .wall-tabs button { flex: 1; width: auto; }
  .wall-meta { margin-top: 24px; }
  .poster-grid { columns: 2 180px; margin-top: 25px; column-gap: 16px; }
  .poster-card { padding: 13px 13px 17px; margin-bottom: 25px; border-radius: 4px 4px 20px 4px; }
  .poster-card:nth-child(n) { --art-height: 188px; }
  .poster-copy h3 { font-size: 23px; }
  .poster-copy > p { font-size: 13px; -webkit-line-clamp: 2; }
  .poster-meta time { margin-left: 0; }
}
@media (max-width: 560px) {
  .poster-grid { columns: 1; width: min(430px, 100%); }
  .poster-card:nth-child(4n + 1) { --art-height: 270px; --tilt: -.7deg; }
  .poster-card:nth-child(4n + 2) { --art-height: 310px; --tilt: .8deg; }
  .poster-card:nth-child(4n + 3) { --art-height: 285px; --tilt: -1deg; }
  .poster-card:nth-child(4n + 4) { --art-height: 260px; --tilt: 1deg; }
  .poster-copy h3 { font-size: 29px; }
}
</style>

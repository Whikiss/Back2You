<script setup>
defineProps({
  name: { type: String, default: "box" },
  size: { type: [Number, String], default: 20 },
});
const paths = {
  "arrow-right": "M4 12h15m-6-6 6 6-6 6",
  "arrow-left": "M20 12H5m6-6-6 6 6 6",
  plus: "M12 5v14M5 12h14",
  search: "m21 21-5-5M18 10a8 8 0 1 1-16 0 8 8 0 0 1 16 0",
  pin: "M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0ZM15 10a3 3 0 1 1-6 0 3 3 0 0 1 6 0",
  clock: "M12 7v5l3 2M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0",
  check: "m5 12 4 4L19 6",
  shield: "M12 2 3 6v6c0 5 9 10 9 10s9-5 9-10V6l-9-4Zm-4 10 3 3 5-6",
  box: "m12 3 9 5-9 5-9-5 9-5Zm-9 5v10l9 5 9-5V8M12 13v10M7 5.8l9 5",
  key: "M15 3a6 6 0 0 0-5.6 8.2L2 19v3h4v-3h3v-3l3.8-3.4A6 6 0 1 0 15 3Zm2 4h.01",
  bag: "M5 7h14l2 15H3L5 7Zm3 1V6a4 4 0 0 1 8 0v2",
  phone:
    "M7 2h10a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1Zm3 17h4",
  card: "M3 4h18v16H3V4Zm3 5h4v4H6V9Zm8 0h4m-4 4h4M6 17h12",
  headphones: "M3 13v-2a9 9 0 0 1 18 0v2M3 12h4v9H3v-9Zm14 0h4v9h-4v-9Z",
  close: "m6 6 12 12M6 18 18 6",
  "chevron-down": "m6 9 6 6 6-6",
  refresh:
    "M20 7v5h-5M4 17v-5h5M5 7a8 8 0 0 1 13-2l2 3M4 16l2 3a8 8 0 0 0 13-2",
  logout: "M10 3H3v18h7m4-15 6 6-6 6M8 12h12",
  user: "M17 7a5 5 0 1 1-10 0 5 5 0 0 1 10 0ZM3 22v-3a9 9 0 0 1 18 0v3",
  grid: "M3 3h7v7H3V3Zm11 0h7v7h-7V3ZM3 14h7v7H3v-7Zm11 0h7v7h-7v-7Z",
  list: "M9 5h12M9 12h12M9 19h12M3 5h.01M3 12h.01M3 19h.01",
  return: "M9 5 3 11l6 6M3 11h12a6 6 0 0 1 6 6v2",
  sparkle: "m12 2 2.5 7.5L22 12l-7.5 2.5L12 22l-2.5-7.5L2 12l7.5-2.5L12 2Z",
  book: "M12 5C9 2 5 2 2 3v17c4-1 7-1 10 2 3-3 6-3 10-2V3c-3-1-7-1-10 2Zm0 0v17",
  filter: "M4 7h16M7 12h10M10 17h4",
  heart:
    "M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 22l8.8-9.6a5.5 5.5 0 0 0 0-7.8Z",
  bell:
    "M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9Zm-8 13h4",
  mail: "M3 5h18v14H3V5Zm0 1 9 7 9-7",
};
</script>
<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.65"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <path :d="paths[name] || paths.box" />
  </svg>
</template>

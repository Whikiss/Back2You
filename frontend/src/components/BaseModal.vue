<script setup>
import { onMounted, onBeforeUnmount, ref, useId } from "vue";
import Icon from "./Icon.vue";
defineProps({ title: { type: String, required: true } });
const emit = defineEmits(["close"]);
const dialog = ref(null);
const id = useId();
let previousFocus, previousOverflow;
onMounted(() => {
  previousFocus = document.activeElement;
  previousOverflow = document.body.style.overflow;
  document.body.style.overflow = "hidden";
  dialog.value.showModal();
});
onBeforeUnmount(() => {
  dialog.value?.close();
  document.body.style.overflow = previousOverflow;
  previousFocus?.focus?.();
});
function dismiss(event) {
  if (event.target === dialog.value) {
    const r = dialog.value.getBoundingClientRect();
    if (
      event.clientX < r.left ||
      event.clientX > r.right ||
      event.clientY < r.top ||
      event.clientY > r.bottom
    )
      emit("close");
  }
}
</script>
<template>
  <Teleport to="body"
    ><dialog
      ref="dialog"
      class="modal"
      :aria-labelledby="id"
      @cancel.prevent="emit('close')"
      @click="dismiss"
    >
      <div class="modal-heading">
        <h2 :id="id">{{ title }}</h2>
        <button
          class="icon-button"
          aria-label="关闭弹窗"
          autofocus
          @click="emit('close')"
        >
          <Icon name="close" />
        </button>
      </div>
      <slot /></dialog
  ></Teleport>
</template>

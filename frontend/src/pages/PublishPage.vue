<script setup>
import { computed, reactive, ref } from "vue";
import { RouterLink, useRoute, useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { usePlatform } from "../composables/usePlatform";

const emit = defineEmits(["require-auth"]);
const router = useRouter();
const route = useRoute();
const { account, pending, publish } = usePlatform();
const draft = reactive({
  type: route.query.type === "FOUND" ? "FOUND" : "LOST",
  title: "",
  description: "",
  category: "未分类",
  location: "",
  occurredAt: "",
});
const validation = ref("");
const previewIcon = computed(() => draft.type === "LOST" ? "search" : "box");
const isLost = computed(() => draft.type === "LOST");
const filled = computed(
  () =>
    [draft.title, draft.location, draft.description].filter(
      (value) => value.trim(),
    ).length,
);
const timePreview = computed(() =>
  draft.occurredAt ? draft.occurredAt.replace("T", " · ") : "未填写发生时间",
);

async function submit() {
  if (pending.value) return;
  validation.value = "";
  if (!account.value) {
    emit("require-auth");
    return;
  }
  if (
    [draft.title, draft.location, draft.description].some(
      (value) => !value.trim(),
    )
  ) {
    validation.value = "请补充标题、地点和公开描述。";
    return;
  }
  try {
    await publish({
      ...draft,
      title: draft.title.trim(),
      description: draft.description.trim(),
      location: draft.location.trim(),
      occurredAt: draft.occurredAt || null,
    });
    await router.push("/workspace");
  } catch {
    if (!account.value) emit("require-auth");
  }
}
</script>

<template>
  <div class="publish-page">
    <header class="page-heading publish-heading">
      <div>
        <h1>发布信息</h1>
        <p class="muted">填写物品信息，发布寻物启事或拾物招领。</p>
      </div>
      <RouterLink class="btn quiet" to="/"
        ><Icon name="arrow-left" :size="16" /> 返回失物招领</RouterLink
      >
    </header>

    <div class="publish-layout">
      <form class="panel publish-form" @submit.prevent="submit">
        <div class="form-section-heading">
          <span class="step-number">01</span>
          <div>
            <h2>选择信息类型</h2>
            <p class="muted">丢失物品请选择寻物，拾获物品请选择招领。</p>
          </div>
        </div>
        <fieldset class="type-picker">
          <legend class="sr-only">信息类型</legend>
          <label class="type-choice" :class="{ selected: isLost }">
            <input
              v-model="draft.type"
              type="radio"
              name="item-type"
              value="LOST"
              :disabled="!!pending"
            />
            <span class="choice-icon"><Icon name="search" :size="23" /></span>
            <span
              ><strong>我丢失了物品</strong
              ><small>发布丢失物品的信息</small></span
            >
            <span class="radio-mark"
              ><Icon v-if="isLost" name="check" :size="12"
            /></span>
          </label>
          <label class="type-choice" :class="{ selected: !isLost }">
            <input
              v-model="draft.type"
              type="radio"
              name="item-type"
              value="FOUND"
              :disabled="!!pending"
            />
            <span class="choice-icon"><Icon name="box" :size="23" /></span>
            <span
              ><strong>我拾获了物品</strong
              ><small>发布拾获物品的信息</small></span
            >
            <span class="radio-mark"
              ><Icon v-if="!isLost" name="check" :size="12"
            /></span>
          </label>
        </fieldset>

        <div class="form-section-heading details-heading">
          <span class="step-number">02</span>
          <div>
            <h2>填写物品信息</h2>
            <p class="muted">
              带
              <span class="required-mark">*</span>
              的内容为必填，其余内容可选填。
            </p>
          </div>
        </div>
        <div class="stack form-fields">
          <label class="field"
            ><span>信息标题 <span class="required-mark">*</span></span
            ><input
              v-model="draft.title"
              required
              maxlength="120"
              placeholder="图书馆遗失一副银色耳机"
              :disabled="!!pending"
            /><span class="field-hint"
              ><span>标题应包含物品名称和主要特征</span
              ><span>{{ draft.title.length }}/120</span></span
            ></label
          >
            <label class="field"
              ><span
                >{{ isLost ? "遗失" : "拾获" }}地点
                <span class="required-mark">*</span></span
              ><input
                v-model="draft.location"
                required
                maxlength="255"
                placeholder="图书馆二楼自习区"
                :disabled="!!pending"
            /></label>
          <label class="field"
            ><span>大致发生时间 <span class="optional-label">选填</span></span
            ><input
              v-model="draft.occurredAt"
              class="time-input"
              type="datetime-local"
              :disabled="!!pending"
            /><small class="muted">不确定发生时间时可留空。</small></label
          >
          <label class="field"
            ><span>公开描述 <span class="required-mark">*</span></span
            ><textarea
              v-model="draft.description"
              required
              maxlength="5000"
              rows="5"
              :placeholder="
                isLost
                  ? '描述物品的颜色、外观和遗失位置。'
                  : '描述物品的颜色、外观和拾获情况，不要公开用于核验的独特细节。'
              "
              :disabled="!!pending"
            ></textarea
            ><span class="field-hint"
              ><span>请填写可公开的物品特征和发生情况</span
              ><span>{{ draft.description.length }}/5000</span></span
            ></label
          >
        </div>

        <div class="privacy-note">
          <Icon name="shield" :size="21" />
          <div>
            <strong>请勿公开个人信息和核验细节</strong>
            <p>
              标题、地点和描述等发布内容将公开展示。请勿填写学号、手机号、证件号码或住址。请保留内部标记等独特特征，用于认领核验。
            </p>
          </div>
        </div>
        <p v-if="validation" class="form-validation" role="alert">
          {{ validation }}
        </p>
        <div class="publish-submit">
          <p class="muted">
            {{
              account
                ? "确认内容准确后发布。"
                : "发布需要登录，登录时会保留已填内容。"
            }}
          </p>
          <button class="btn primary" type="submit" :disabled="!!pending">
            {{ pending ? "正在发布…" : account ? "确认发布" : "登录并发布"
            }}<Icon name="arrow-right" :size="17" />
          </button>
        </div>
      </form>

      <aside class="publish-sidebar">
        <section class="preview-section" aria-label="信息实时预览">
          <div class="preview-label">
            <span>实时预览</span
            ><span class="preview-live"><span></span>随填写更新</span>
          </div>
          <article class="preview-card">
            <div class="preview-art" :class="{ found: !isLost }">
              <span class="art-circle circle-one"></span
              ><span class="art-circle circle-two"></span
              ><span class="preview-object"
                ><Icon :name="previewIcon" :size="64" /></span
              ><span class="preview-category">{{
                isLost ? "寻物" : "招领"
              }}</span>
            </div>
            <div class="preview-content">
              <span class="badge" :class="isLost ? 'lost' : 'found'">{{
                isLost ? "寻物启事" : "拾物招领"
              }}</span>
              <h3>{{ draft.title.trim() || "信息标题" }}</h3>
              <p class="preview-description">
                {{ draft.description.trim() || "公开描述将在这里显示。" }}
              </p>
              <div class="preview-meta">
                <Icon name="pin" :size="15" /><span>{{
                  draft.location.trim() || "未填写地点"
                }}</span>
              </div>
              <div class="preview-meta">
                <Icon name="clock" :size="15" /><span>{{ timePreview }}</span>
              </div>
            </div>
          </article>
          <p class="preview-footnote">
            预览仅展示公开内容，不包含任何认领凭证。
          </p>
        </section>
        <section class="panel next-steps">
          <h2>发布及交接流程</h2>
          <ol>
            <li :class="{ current: filled < 3 }">
              <span>1</span>
              <div>
                <strong>填写并发布</strong>
                <p>填写物品特征、地点和发生情况。</p>
              </div>
            </li>
            <li :class="{ current: filled === 3 }">
              <span>2</span>
              <div>
                <strong>管理发布和认领</strong>
                <p>在个人中心查看发布记录和认领状态。</p>
              </div>
            </li>
            <li>
              <span>3</span>
              <div>
                <strong>核验并交接</strong>
                <p>当面核验物品，实际交接后双方确认。</p>
              </div>
            </li>
          </ol>
        </section>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.publish-heading {
  margin-bottom: 30px;
}
.heading-dot {
  color: #2c50d6;
}
.publish-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 326px;
  gap: 28px;
  align-items: start;
}
.publish-form {
  padding: 32px;
}
.form-section-heading {
  display: flex;
  gap: 13px;
  align-items: flex-start;
}
.form-section-heading h2 {
  font-size: 17px;
  margin: 0 0 7px;
}
.form-section-heading p {
  font-size: 14px;
  margin: 0;
  line-height: 1.7;
}
.step-number {
  font-size: 11px;
  color: #3156d8;
  background: #eef1fc;
  width: 29px;
  height: 29px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  border-radius: 9px;
  font-weight: 700;
}
.type-picker {
  padding: 0;
  border: 0;
  margin: 23px 0 0;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 13px;
}
.type-choice {
  position: relative;
  display: flex;
  gap: 12px;
  align-items: center;
  border: 1px solid #e5e6ec;
  border-radius: 12px;
  padding: 19px 15px;
  cursor: pointer;
  transition:
    background 0.18s,
    border-color 0.18s;
}
.type-choice.selected {
  background: #f4f6ff;
  border-color: #3659d9;
}
.type-choice:focus-within {
  outline: 3px solid #cbd5ff;
  outline-offset: 3px;
}
.type-choice input {
  position: absolute;
  opacity: 0;
  width: 1px;
  height: 1px;
}
.choice-icon {
  color: #3157d7;
  display: flex;
}
.type-choice strong {
  display: block;
  font-size: 14px;
}
.type-choice small {
  display: block;
  color: #838998;
  font-size: 13px;
  margin-top: 6px;
}
.radio-mark {
  margin-left: auto;
  width: 16px;
  height: 16px;
  border: 1px solid #d0d5e1;
  border-radius: 50%;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  color: white;
}
.selected .radio-mark {
  background: #3156d8;
  border-color: #3156d8;
}
.details-heading {
  border-top: 1px solid #edeef2;
  padding-top: 28px;
  margin-top: 29px;
}
.form-fields {
  margin-top: 24px;
  gap: 21px;
}
.required-mark {
  color: #3156d8;
}
.field-hint {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  color: #8a8f9d;
  font-size: 11px !important;
  line-height: 1.6;
}
.field-hint > span:last-child {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.optional-label {
  color: #9298a5;
  font-size: 11px;
  font-weight: 400;
  margin-left: 7px;
}
.time-input {
  max-width: 100%;
}
.privacy-note {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  background: #f5f7fc;
  border-radius: 10px;
  padding: 16px;
  margin-top: 24px;
  color: #52617d;
}
.privacy-note > svg {
  flex-shrink: 0;
  color: #4967c5;
  margin-top: 1px;
}
.privacy-note strong {
  font-size: 14px;
  font-weight: 600;
}
.privacy-note p {
  font-size: 14px;
  line-height: 1.9;
  margin: 6px 0 0;
  color: #7c8596;
}
.publish-submit {
  border-top: 1px solid #edeef2;
  margin-top: 26px;
  padding-top: 23px;
  display: flex;
  gap: 20px;
  align-items: center;
  justify-content: space-between;
}
.publish-submit p {
  font-size: 14px;
  line-height: 1.8;
  margin: 0;
  max-width: 260px;
}
.publish-submit .btn {
  white-space: nowrap;
  flex-shrink: 0;
}
.form-validation {
  color: #ad3b3b;
  font-size: 14px;
  line-height: 1.8;
}
.publish-sidebar {
  display: grid;
  gap: 25px;
}
.preview-label {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 14px;
  font-weight: 600;
  margin: 2px 1px 13px;
}
.preview-live {
  font-size: 11px;
  color: #969ca8;
  font-weight: 400;
  display: flex;
  gap: 6px;
  align-items: center;
}
.preview-live > span {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #6d9a84;
}
.preview-card {
  border: 1px solid #e3e6ee;
  background: #fff;
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 8px 24px #2c3a6510;
}
.preview-art {
  height: 204px;
  background: #edf0fb;
  position: relative;
  display: grid;
  place-items: center;
  overflow: hidden;
  color: #4e69bb;
}
.preview-art.found {
  background: #edf2ef;
  color: #688571;
}
.art-circle {
  position: absolute;
  border: 1px solid currentColor;
  border-radius: 50%;
  opacity: 0.12;
  width: 230px;
  height: 230px;
}
.circle-one {
  left: -110px;
  top: -100px;
}
.circle-two {
  right: -100px;
  bottom: -125px;
  width: 290px;
  height: 290px;
}
.preview-object {
  display: grid;
  place-items: center;
  transform: rotate(-10deg);
}
.preview-category {
  position: absolute;
  left: 18px;
  bottom: 16px;
  font-size: 10px;
  letter-spacing: 1px;
  opacity: 0.75;
}
.preview-content {
  padding: 23px;
}
.preview-content h3 {
  font-size: 17px;
  line-height: 1.55;
  margin: 14px 0 10px;
  overflow-wrap: anywhere;
}
.preview-description {
  font-size: 14px;
  line-height: 1.9;
  color: #8a8f9c;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  white-space: pre-line;
  overflow-wrap: anywhere;
  min-height: 68px;
}
.preview-meta {
  display: flex;
  gap: 7px;
  align-items: flex-start;
  color: #9196a2;
  font-size: 13px;
  margin-top: 12px;
  line-height: 1.6;
}
.preview-meta svg {
  flex-shrink: 0;
}
.preview-meta span {
  overflow-wrap: anywhere;
  min-width: 0;
}
.preview-footnote {
  font-size: 11px;
  line-height: 1.8;
  color: #969ca9;
  text-align: center;
  margin: 12px 0 0;
}
.next-steps {
  padding: 24px !important;
  background: #f7f8fb !important;
}
.next-steps h2 {
  font-size: 15px;
  margin: 0 0 23px;
}
.next-steps ol {
  list-style: none;
  margin: 0;
  padding: 0;
}
.next-steps li {
  display: flex;
  gap: 12px;
  position: relative;
  padding-bottom: 24px;
}
.next-steps li:last-child {
  padding-bottom: 0;
}
.next-steps li:not(:last-child):before {
  position: absolute;
  content: "";
  top: 25px;
  left: 11px;
  bottom: 3px;
  border-left: 1px dashed #d7dce8;
}
.next-steps li > span {
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  background: #e9ecf3;
  color: #9097aa;
  font-size: 13px;
  border-radius: 50%;
  flex-shrink: 0;
}
.next-steps li.current > span {
  background: #e0e7ff;
  color: #3156d8;
}
.next-steps strong {
  display: block;
  font-size: 14px;
  font-weight: 600;
  margin-top: 3px;
  color: #555f76;
}
.next-steps p {
  font-size: 14px;
  color: #969cab;
  margin: 6px 0 0;
  line-height: 1.7;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}
@media (max-width: 1100px) {
  .publish-layout {
    grid-template-columns: minmax(0, 1fr) 285px;
    gap: 20px;
  }
  .publish-form {
    padding: 24px;
  }
  .type-choice {
    padding: 16px 11px;
    gap: 8px;
  }
  .type-choice small {
    font-size: 12px;
  }
}
@media (max-width: 900px) {
  .publish-layout {
    grid-template-columns: 1fr;
  }
  .publish-sidebar {
    grid-template-columns: 1fr 1fr;
    align-items: start;
  }
  .preview-art {
    height: 165px;
  }
}
@media (max-width: 600px) {
  .publish-form {
    padding: 21px 17px;
  }
  .type-picker {
    grid-template-columns: 1fr;
  }
  .type-choice small {
    font-size: 14px;
  }
  .publish-sidebar {
    grid-template-columns: 1fr;
  }
  .publish-submit {
    align-items: stretch;
    flex-direction: column;
    gap: 15px;
  }
  .publish-submit p {
    max-width: none;
  }
  .publish-submit .btn {
    justify-content: center;
  }
  .preview-section {
    max-width: 400px;
    width: 100%;
    margin: auto;
  }
  .next-steps {
    padding: 22px !important;
  }
  .field-hint {
    font-size: 11px !important;
  }
  .publish-heading .btn {
    margin-top: 8px;
  }
  .form-section-heading h2 {
    font-size: 16px;
  }
}
</style>

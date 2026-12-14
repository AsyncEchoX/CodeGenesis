<template>
  <!-- These illustrations represent prompt types, not published applications. -->
  <svg aria-hidden="true" viewBox="0 0 300 154" fill="none">
    <g v-if="kind === 'blog'">
      <rect width="300" height="154" fill="#e1ebe2" />
      <rect x="30" y="19" width="240" height="167" rx="7" fill="#fbfaf4" />
      <g fill="#233f36">
        <path d="m44 37 5-9 5 9zm6 0 4-6 4 6z" />
        <text x="61" y="36" font-size="8" font-family="Georgia,serif" font-weight="bold">
          Journal
        </text>
        <path d="M192 32h14v2h-14zm22 0h14v2h-14zm22 0h14v2h-14z" opacity=".6" />
      </g>
      <clipPath :id="clipId"><rect x="42" y="45" width="216" height="84" rx="3" /></clipPath>
      <g :clip-path="`url(#${clipId})`">
        <path fill="#f3dab1" d="M42 45h216v84H42z" />
        <circle cx="198" cy="70" r="17" fill="#fffcda" />
        <path fill="#c7b994" d="m42 77 18-10 23 9 23-2 30 13 24-5 17-6 27 11 32-16 22 6v53H42z" />
        <path fill="#849f89" d="m42 87 31-11 34 10 23 6 24 2 43-11 18 5 21-5 22-9v56H42z" />
        <path fill="#477963" d="M42 74q28 0 51 13t56 16l57-11q30-3 52-14v52H42z" />
        <path fill="#d7d5ab" d="M136 102h68l-45 8 42 2-56 8 16 10H89l44-14 36-3-32-4 35-6z" />
        <path
          fill="#214f41"
          d="M42 86q35 3 62 16l45 7-52 14-10 7H42zm216 1q-23 9-43 12l-30 8 32 4-46 9-8 10h95z"
        />
        <path
          v-for="(h, i) in [39, 55, 30, 40, 21, 17, 14, 13, 12, 20, 25, 23, 47, 32, 45]"
          :key="i"
          fill="#143b31"
          :transform="
            'translate(' + (i < 8 ? 44 + i * 9 : 201 + (i - 8) * 9) + ',128) scale(' + h / 40 + ')'
          "
          d="M0-40 6-24 3-25 9-12 5-14 12 1h-24l7-15-4 2 6-13-3 1z"
        />
      </g>
      <path stroke="#254a3c" stroke-width="4" d="M43 141h64m11 0h45" />
      <path stroke="#bccec2" stroke-width="3" d="M43 150h166" />
    </g>
    <g v-else-if="kind === 'company'">
      <rect width="300" height="154" fill="#e2e4f8" />
      <rect x="30" y="19" width="240" height="167" rx="7" fill="#202342" />
      <path fill="#cfcdff" d="m45 36 4-8h4l-4 8zm6 0 4-8h4l-4 8z" />
      <path stroke="#8386aa" stroke-width="2" d="M132 32h18m7 0h18m7 0h18" />
      <rect x="225" y="28" width="30" height="9" rx="4.5" fill="#a9a5ff" />
      <text
        x="46"
        y="72"
        font-family="Arial,sans-serif"
        font-size="18"
        font-weight="bold"
        letter-spacing="-1"
        fill="white"
      >
        Build better.
      </text>
      <path stroke="#8b90aa" stroke-width="2" d="M47 83h78m-78 6h54" />
      <rect x="46" y="101" width="44" height="13" rx="3" fill="#8982ff" />
      <path stroke="#f7f8ff" d="M52 107.5h21m6 0h5m-2-2 2 2-2 2" />
      <g v-for="i in 3" :key="i" :transform="'translate(210 ' + (117 - i * 16) + ')'">
        <path fill="#6e63ea" d="M-42 0v10L0 31V21z" />
        <path fill="#534bc6" d="M42 0v10L0 31V21z" />
        <path :fill="i === 3 ? '#cbc9ff' : '#938cf6'" d="M-42 0 0-21 42 0 0 21z" />
      </g>
      <path stroke="white" stroke-width="2" d="m200 64-10 5 10 5m20-10 10 5-10 5m-5-13-10 16" />
      <path stroke="#424563" d="M45 135h210" />
      <path stroke="#555978" stroke-width="5" d="M50 147h35m14 0h31m20 0h32m16 0h43" />
    </g>
    <g v-else-if="kind === 'shop'">
      <rect width="300" height="154" fill="#f9dfce" />
      <rect x="30" y="19" width="240" height="167" rx="7" fill="#fffaf6" />
      <path
        stroke="#271f1b"
        stroke-width="1.6"
        d="M44 31h10m-10 4h10m189-4h10v7h-10zm3 0q2-7 4 0"
      />
      <text
        x="150"
        y="37"
        text-anchor="middle"
        font-family="Georgia,serif"
        font-style="italic"
        font-weight="bold"
        font-size="12"
        fill="#252220"
      >
        Stereo
      </text>
      <rect x="41" y="45" width="218" height="87" rx="4" fill="#ffb58c" />
      <g
        fill="#49291d"
        font-family="Arial,sans-serif"
        font-weight="900"
        font-size="20"
        letter-spacing="-1"
      >
        <text x="55" y="78">PURE</text>
        <text x="55" y="97">SOUND.</text>
      </g>
      <rect x="55" y="108" width="38" height="11" rx="6" fill="#43271d" />
      <path stroke="#fffaf6" stroke-width="1.5" d="M63 113.5h21" />
      <g transform="rotate(18 200 93)">
        <path stroke="#92381a" stroke-width="11" d="M169 99v-9a31 31 0 0 1 62 0v9" />
        <path stroke="#ff6428" stroke-width="8" d="M168 99v-9a31 31 0 0 1 62 0v9" />
        <path stroke="#ff9866" stroke-width="2" d="M166 90a33 33 0 0 1 66 0" />
        <g
          v-for="i in [1, -1]"
          :key="i"
          :transform="'translate(200 0) scale(' + i + ' 1) rotate(-10 28 106)'"
        >
          <rect x="16" y="88" width="14" height="36" rx="7" fill="#8e3117" />
          <rect x="22" y="86" width="15" height="36" rx="7" fill="#d34111" />
          <rect x="27" y="90" width="14" height="27" rx="7" fill="#ff6933" />
          <rect x="32" y="92" width="7" height="19" rx="4" fill="#ff8b54" />
        </g>
      </g>
      <rect
        v-for="i in 3"
        :key="i"
        :x="41 + (i - 1) * 75"
        y="141"
        width="68"
        height="25"
        rx="3"
        fill="#f2e9e3"
      />
    </g>
    <g v-else>
      <rect width="300" height="154" fill="#f2eac6" />
      <rect x="30" y="19" width="240" height="167" rx="7" fill="#fffdf4" />
      <g fill="#1c251f">
        <text x="44" y="37" font-size="9" font-family="Arial" font-weight="700">Studio®</text>
        <path d="M44 46h212v1H44zm165-14h16v2h-16zm24 0h20v2h-20z" />
        <text x="43" y="83" font-family="Georgia,serif" font-size="32" letter-spacing="-2">
          Selected
        </text>
        <text
          x="43"
          y="110"
          font-family="Georgia,serif"
          font-size="32"
          font-style="italic"
          letter-spacing="-1"
        >
          Works
        </text>
        <path stroke="#1c251f" stroke-width="2" fill="none" d="m137 106 13-13m-13 0h13v13" />
      </g>
      <g transform="translate(211 89) rotate(12)">
        <ellipse
          v-for="i in 12"
          :key="i"
          cy="-21"
          rx="8.8"
          ry="19"
          :transform="'rotate(' + i * 30 + ')'"
          fill="#f4be25"
        />
        <circle r="11" fill="#212319" />
      </g>
      <path fill="#202322" d="M44 135h102v20H44z" />
      <path fill="#fb7955" d="M153 135h103v20H153z" />
      <path
        stroke="#dad6bf"
        stroke-width="2"
        d="M57 154q20-28 40 0m-30 0q20-28 40 0m-30 0q20-28 40 0"
      />
    </g>
  </svg>
</template>
<script setup lang="ts">
import { useId } from 'vue'

defineProps<{ kind: 'blog' | 'company' | 'shop' | 'portfolio' }>()
const clipId = `journal-${useId()}`
</script>

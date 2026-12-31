import type { ComponentType } from "react";

/**
 * 입점 온보딩 6단계 일러스트 v2 장면 (viewBox 0 0 440 340).
 * 색과 움직임은 styles/components/onboarding-step-illustration.css 의 ill-* 클래스가 정한다.
 */

interface SymbolPlacement {
  x: string;
  y: string;
  width: string;
  height: string;
}

function SymPlanter(placement: SymbolPlacement) {
  return (
    <svg viewBox="0 0 64 88" {...placement}>
      <ellipse cx="34" cy="83" rx="18" ry="4" className="ill-f-shd" opacity="0.55" />
      <path d="M31 54 C28 36 16 26 8 23 C14 33 21 43 29 55 Z" className="ill-f-wshd" />
      <path d="M34 54 C39 36 50 25 58 22 C52 33 44 43 35 55 Z" className="ill-f-wshd" />
      <path d="M31 54 C27 32 23 16 28 5 C35 16 36 33 33 54 Z" className="ill-f-wlit" />
      <path d="M32 54 C24 41 14 36 6 38 C13 45 22 49 31 55 Z" className="ill-f-wmid" />
      <path d="M34 54 C42 40 52 34 60 36 C53 43 44 49 35 55 Z" className="ill-f-wmid" />
      <path d="M30 51 C28 35 27 21 29 10" className="ill-d2" />
      <path d="M30 52 C24 42 17 34 11 27" className="ill-d2" />
      <path d="M34 52 C41 42 48 33 55 26" className="ill-d2" />
      <path d="M18 54 H46 L42 81 Q32 85 22 81 Z" className="ill-f-wmid" />
      <path d="M32 54 H46 L42 81 Q37 83 32 83 Z" className="ill-f-wshd" />
      <rect x="16" y="50" width="32" height="6" rx="2.5" className="ill-f-wlit" />
      <path d="M32 50 H45.5 A2.5 2.5 0 0 1 48 52.5 V53.5 A2.5 2.5 0 0 1 45.5 56 H32 Z" className="ill-f-wmid" />
    </svg>
  );
}

function SymWindow(placement: SymbolPlacement) {
  return (
    <svg viewBox="0 0 110 156" {...placement}>
      <path d="M4 150 V56 A51 51 0 0 1 106 56 V150 Z" className="ill-f-shade" />
      <path d="M11 146 V56 A44 44 0 0 1 99 56 V146 Z" className="ill-f-beam" />
      <path d="M11 94 L72 22 A44 44 0 0 1 99 56 V66 L26 146 H11 Z" className="ill-f-lit" opacity="0.22" />
      <rect x="53.5" y="10" width="3" height="136" className="ill-f-mid" />
      <rect x="11" y="84" width="88" height="3" className="ill-f-mid" />
      <rect x="0" y="146" width="110" height="5" rx="2" className="ill-f-lit" />
      <rect x="2" y="151" width="106" height="4" rx="1.5" className="ill-f-shade" />
    </svg>
  );
}

function SymMug(placement: SymbolPlacement) {
  return (
    <svg viewBox="0 0 28 26" {...placement}>
      <ellipse cx="12" cy="24" rx="8" ry="2" className="ill-f-shd" opacity="0.45" />
      <rect x="4" y="8" width="14" height="15" rx="3" className="ill-f-wlit" />
      <path d="M12 8 H15 A3 3 0 0 1 18 11 V20 A3 3 0 0 1 15 23 H12 Z" className="ill-f-wmid" />
      <path d="M18 11 H21 A3 3 0 0 1 21 18 H18" className="ill-d1" />
      <path d="M9 5 C9 2.5 11 2.5 11 5 M13.5 5 C13.5 2.5 15.5 2.5 15.5 5" className="ill-d2" />
    </svg>
  );
}

function SymCheck(placement: SymbolPlacement) {
  return (
    <svg viewBox="0 0 32 32" {...placement}>
      <circle cx="16" cy="17" r="14" className="ill-f-shd" opacity="0.35" />
      <circle cx="16" cy="15" r="14" className="ill-f-acc" />
      <path d="M16 1 A14 14 0 0 1 30 15 A14 14 0 0 1 16 29 Z" className="ill-f-accd" opacity="0.35" />
      <path d="M10.2 15.2 L14.2 19.2 L22.2 11.2" className="ill-d-acci" />
    </svg>
  );
}

function BasicScene() {
  return (
    <>
      <g>
        <rect x="18" y="18" width="404" height="252" rx="20" className="ill-f-wall" />
        <path d="M18 270 H422 V298 A18 18 0 0 1 404 316 H36 A18 18 0 0 1 18 298 Z" className="ill-f-floor" />
        <polygon points="56,56 154,56 268,270 118,270" className="ill-f-beam" opacity="0.55" />
        <polygon points="118,270 268,270 296,306 138,306" className="ill-f-lit" opacity="0.14" />
      </g>
      <g>
        <rect x="18" y="264" width="404" height="6" className="ill-f-shade" />
        <ellipse cx="226" cy="294" rx="152" ry="14" className="ill-f-mid" opacity="0.55" />
        <ellipse cx="226" cy="294" rx="134" ry="9" className="ill-f-lit" opacity="0.18" />
      </g>
      <g>
        <SymWindow x="48" y="42" width="102" height="146" />
        <rect x="342" y="84" width="46" height="58" rx="4" className="ill-f-shade" />
        <rect x="346" y="88" width="38" height="50" rx="2" className="ill-f-wlit" />
        <path d="M352 126 C356 112 366 106 378 126 Z" className="ill-f-wmid" />
        <circle cx="371" cy="103" r="4.5" className="ill-f-wshd" />
      </g>
      <g>
        <SymPlanter x="28" y="206" width="60" height="82" />
        <g className="ill-anim-person">
          <path d="M294 128 C294 114 316 114 318 128 C320 138 313 147 306 147 C298 147 293 139 294 128 Z" className="ill-f-wlit" />
          <path d="M293 128 C292 112 313 108 320 120 C322 125 321 131 318 134 C316 124 307 121 298 124 C295 125 294 127 293 128 Z" className="ill-f-hair" />
          <path d="M301 144 H311 V154 H301 Z" className="ill-f-wmid" />
          <path d="M276 206 C277 170 286 154 306 154 C326 154 336 168 338 206 Z" className="ill-f-flit" />
          <path d="M308 154 C326 155 336 168 338 206 H312 C312 184 312 166 308 154 Z" className="ill-f-fshd" />
          <path d="M296 154 L306 166 L316 154" className="ill-f-wlit" opacity="0.6" />
          <path d="M286 164 C272 160 264 150 258 136 L267 131 C274 142 281 149 293 153 Z" className="ill-f-flit" />
          <path d="M286 164 C275 161 268 154 263 144 L268 141 C273 148 280 153 290 156 Z" className="ill-f-fshd" />
          <path d="M255 135 C252 131 255 124 261 124 C266 124 268 129 267 134 Z" className="ill-f-wlit" />
          <path d="M332 168 C338 180 338 194 334 206 H322 C324 195 325 184 321 174 Z" className="ill-f-fshd" />
        </g>
      </g>
      <g>
        <polygon points="94,284 374,284 388,296 106,296" className="ill-f-shd" opacity="0.5" />
        <rect x="96" y="206" width="268" height="78" rx="6" className="ill-f-mid" />
        <path d="M334 206 H358 A6 6 0 0 1 364 212 V284 H334 Z" className="ill-f-shade" />
        <rect x="114" y="220" width="204" height="48" rx="4" className="ill-f-wmid" />
        <path d="M114 220 H318 V226 H114 Z" className="ill-f-wshd" opacity="0.45" />
        <rect x="88" y="196" width="284" height="10" rx="4" className="ill-f-lit" />
        <rect x="90" y="204" width="280" height="4" rx="1.5" className="ill-f-shade" />
        <g className="ill-anim-hero">
          <line x1="184" y1="74" x2="184" y2="96" className="ill-d1" />
          <line x1="242" y1="74" x2="242" y2="96" className="ill-d1" />
          <circle cx="184" cy="74" r="3" className="ill-f-lit" />
          <circle cx="242" cy="74" r="3" className="ill-f-lit" />
          <rect x="163" y="100" width="106" height="54" rx="9" className="ill-f-shd" opacity="0.4" />
          <rect x="158" y="94" width="106" height="54" rx="9" className="ill-f-paper" />
          <path d="M255 94 H255 A9 9 0 0 1 264 103 V139 A9 9 0 0 1 255 148 H248 V94 Z" className="ill-f-paper2" />
          <rect x="168" y="104" width="24" height="34" rx="5" className="ill-f-acc" />
        </g>
        <g className="ill-anim-sub">
          <polygon points="124,196 184,196 190,200 130,200" className="ill-f-shd" opacity="0.35" />
          <path d="M132 196 L140 164 H184 L176 196 Z" className="ill-f-lit" />
          <path d="M174 164 H184 L176 196 H168 Z" className="ill-f-mid" />
          <rect x="122" y="193" width="66" height="4" rx="2" className="ill-f-paper2" />
          <SymMug x="202" y="172" width="26" height="24" />
          <rect x="236" y="188" width="32" height="8" rx="2" className="ill-f-paper" />
          <rect x="238" y="192" width="30" height="4" rx="1.5" className="ill-f-paper2" />
        </g>
      </g>
      <g>
        <g className="ill-anim-hero">
          <rect x="202" y="111" width="46" height="5" rx="2.5" className="ill-f-mid" />
          <rect x="202" y="122" width="34" height="4" rx="2" className="ill-f-flit" />
          <rect x="202" y="131" width="24" height="3" rx="1.5" className="ill-f-paper2" />
        </g>
        <line x1="132" y1="234" x2="298" y2="234" className="ill-d2" />
        <line x1="132" y1="246" x2="298" y2="246" className="ill-d2" />
        <line x1="132" y1="258" x2="298" y2="258" className="ill-d2" />
      </g>
      <g>
        <g className="ill-anim-accent">
          <circle cx="180" cy="116" r="4.5" className="ill-f-acci" />
          <path d="M173 130 C175 124 185 124 187 130" className="ill-d-acci" />
        </g>
      </g>
      <g>
        <g className="ill-anim-accent">
          <line x1="148" y1="90" x2="141" y2="83" className="ill-d-acc" />
          <line x1="211" y1="64" x2="211" y2="55" className="ill-d-acc" />
          <line x1="274" y1="90" x2="281" y2="83" className="ill-d-acc" />
        </g>
      </g>
    </>
  );
}

function BusinessLegalScene() {
  return (
    <>
      <g>
        <rect x="18" y="18" width="404" height="252" rx="20" className="ill-f-wall" />
        <path d="M18 270 H422 V298 A18 18 0 0 1 404 316 H36 A18 18 0 0 1 18 298 Z" className="ill-f-floor" />
        <polygon points="74,24 194,24 310,270 144,270" className="ill-f-beam" opacity="0.48" />
      </g>
      <g>
        <rect x="18" y="264" width="404" height="6" className="ill-f-shade" />
        <ellipse cx="222" cy="296" rx="148" ry="12" className="ill-f-shd" opacity="0.32" />
      </g>
      <g>
        <polygon points="56,238 384,238 394,250 66,250" className="ill-f-shd" opacity="0.45" />
        <rect x="78" y="240" width="12" height="54" rx="2" className="ill-f-wshd" />
        <rect x="350" y="240" width="12" height="54" rx="2" className="ill-f-wshd" />
        <rect x="86" y="240" width="4" height="54" className="ill-f-wmid" />
        <rect x="358" y="240" width="4" height="54" className="ill-f-wmid" />
        <rect x="52" y="228" width="336" height="12" rx="4" className="ill-f-wlit" />
        <rect x="54" y="236" width="332" height="5" rx="2" className="ill-f-wmid" />
        <rect x="84" y="76" width="102" height="132" rx="8" className="ill-f-shd" opacity="0.35" />
        <rect x="78" y="70" width="102" height="132" rx="8" className="ill-f-mid" />
        <path d="M170 70 H172 A8 8 0 0 1 180 78 V194 A8 8 0 0 1 172 202 H170 Z" className="ill-f-shade" />
        <rect x="88" y="80" width="82" height="112" rx="4" className="ill-f-paper" />
        <rect x="96" y="88" width="66" height="12" rx="3" className="ill-f-paper2" />
      </g>
      <g>
        <g className="ill-anim-sub">
          <rect x="196" y="78" width="118" height="150" rx="8" className="ill-f-paper2" />
        </g>
        <g className="ill-anim-hero">
          <rect x="214" y="70" width="122" height="158" rx="9" className="ill-f-shd" opacity="0.3" />
          <rect x="208" y="64" width="122" height="158" rx="9" className="ill-f-paper" />
          <rect x="222" y="78" width="54" height="9" rx="4" className="ill-f-accs" />
          <rect x="222" y="78" width="22" height="9" rx="4" className="ill-f-acc" />
        </g>
        <g className="ill-anim-sub">
          <ellipse cx="354" cy="228" rx="16" ry="3.5" className="ill-f-shd" opacity="0.45" />
          <rect x="340" y="212" width="28" height="15" rx="3" className="ill-f-wmid" />
          <rect x="354" y="212" width="14" height="15" rx="2" className="ill-f-wshd" />
          <path d="M348 212 C348 197 344 190 354 187 C364 190 360 197 360 212 Z" className="ill-f-wlit" />
          <path d="M354 187 C364 190 360 197 360 212 H354 Z" className="ill-f-wmid" />
        </g>
      </g>
      <g>
        <rect x="102" y="108" width="54" height="4" rx="2" className="ill-f-mid" />
        <rect x="102" y="118" width="44" height="3.5" rx="1.75" className="ill-f-flit" />
        <rect x="102" y="127" width="48" height="3.5" rx="1.75" className="ill-f-paper2" />
        <g className="ill-anim-hero">
          <rect x="244" y="106" width="68" height="4.5" rx="2" className="ill-f-mid" />
          <rect x="244" y="114" width="52" height="3" rx="1.5" className="ill-f-paper2" />
          <rect x="244" y="132" width="64" height="4.5" rx="2" className="ill-f-mid" />
          <rect x="244" y="140" width="46" height="3" rx="1.5" className="ill-f-paper2" />
          <rect x="244" y="158" width="60" height="4.5" rx="2" className="ill-f-mid" />
          <rect x="244" y="166" width="42" height="3" rx="1.5" className="ill-f-paper2" />
          <line x1="222" y1="186" x2="314" y2="186" className="ill-d2" />
          <path d="M226 206 C236 192 246 211 258 198 C268 189 278 208 292 200" className="ill-d1" />
        </g>
      </g>
      <g>
        <g className="ill-anim-accent">
          <polygon points="122,168 115,186 127,181 139,186 132,168" className="ill-f-accd" />
          <circle cx="127" cy="160" r="13" className="ill-f-acc" />
          <path d="M121.5 160 L125.5 164 L133 156" className="ill-d-acci" />
        </g>
        <g className="ill-anim-check-1">
          <rect x="222" y="103" width="15" height="15" rx="4" className="ill-f-acc" />
          <path d="M226 110.5 L228.8 113.3 L233.5 107.8" className="ill-d-acci" />
        </g>
        <g className="ill-anim-check-2">
          <rect x="222" y="129" width="15" height="15" rx="4" className="ill-f-acc" />
          <path d="M226 136.5 L228.8 139.3 L233.5 133.8" className="ill-d-acci" />
        </g>
        <g className="ill-anim-check-3">
          <rect x="222" y="155" width="15" height="15" rx="4" className="ill-f-acc" />
          <path d="M226 162.5 L228.8 165.3 L233.5 159.8" className="ill-d-acci" />
        </g>
      </g>
      <g>
        <SymPlanter x="22" y="208" width="54" height="78" />
        <g className="ill-anim-person">
          <path d="M396 134 L334 176 L346 194 L406 156 Z" className="ill-f-flit" />
          <path d="M340 185 L401 145 L406 156 L346 194 Z" className="ill-f-fshd" />
          <path d="M332 174 L346 196 L338 201 L324 179 Z" className="ill-f-paper" />
          <path d="M326 181 C316 182 308 189 306 197 C305 203 312 206 319 203 L336 195 Z" className="ill-f-wlit" />
          <path d="M312 197 C316 199 324 196 334 191 L336 195 L319 203 C313 205 309 202 312 197 Z" className="ill-f-wmid" />
          <polygon points="326,174 333,181 301,204 294,199" className="ill-f-hair" />
          <polygon points="294,199 301,204 290,208" className="ill-f-wlit" />
        </g>
      </g>
      <g>
        <g className="ill-anim-accent">
          <circle cx="127" cy="160" r="19" className="ill-d-acc" opacity="0.35" strokeDasharray="3 4" />
        </g>
      </g>
    </>
  );
}

function BusinessTypeScene() {
  return (
    <>
      <g>
        <rect x="18" y="18" width="404" height="252" rx="20" className="ill-f-wall" />
        <path d="M18 270 H422 V298 A18 18 0 0 1 404 316 H36 A18 18 0 0 1 18 298 Z" className="ill-f-floor" />
        <polygon points="168,54 272,54 342,270 156,270" className="ill-f-beam" opacity="0.5" />
      </g>
      <g>
        <rect x="18" y="264" width="404" height="6" className="ill-f-shade" />
        <ellipse cx="222" cy="292" rx="146" ry="16" className="ill-f-wmid" opacity="0.45" />
        <ellipse cx="222" cy="292" rx="124" ry="11" className="ill-f-wlit" opacity="0.28" />
        <line x1="126" y1="292" x2="318" y2="292" className="ill-d2" strokeDasharray="4 6" />
      </g>
      <g>
        <SymWindow x="165" y="34" width="110" height="154" />
        <polygon points="36,272 96,272 104,282 44,282" className="ill-f-shd" opacity="0.45" />
        <rect x="36" y="138" width="58" height="134" rx="5" className="ill-f-mid" />
        <rect x="86" y="138" width="8" height="134" rx="2" className="ill-f-shade" />
        <rect x="42" y="146" width="42" height="34" rx="2" className="ill-f-wall" />
        <rect x="42" y="186" width="42" height="34" rx="2" className="ill-f-wall" />
        <rect x="42" y="226" width="42" height="36" rx="2" className="ill-f-wall" />
        <rect x="46" y="156" width="8" height="24" rx="1.5" className="ill-f-wlit" />
        <rect x="55" y="160" width="7" height="20" rx="1.5" className="ill-f-wmid" />
        <rect x="63" y="153" width="9" height="27" rx="1.5" className="ill-f-acc" />
        <rect x="73" y="162" width="7" height="18" rx="1.5" className="ill-f-lit" />
        <rect x="47" y="206" width="24" height="6" rx="1.5" className="ill-f-wmid" />
        <rect x="49" y="212" width="22" height="6" rx="1.5" className="ill-f-lit" />
        <ellipse cx="75" cy="212" rx="5" ry="7" className="ill-f-wlit" />
      </g>
      <g>
        <g className="ill-anim-lamp">
          <ellipse cx="340" cy="276" rx="14" ry="3.5" className="ill-f-shd" opacity="0.45" />
          <rect x="338" y="116" width="4" height="160" className="ill-f-wshd" />
          <polygon points="322,120 331,94 349,94 358,120" className="ill-f-wlit" />
          <polygon points="340,94 349,94 358,120 340,120" className="ill-f-wmid" />
        </g>
        <g className="ill-anim-chair-l">
          <ellipse cx="144" cy="284" rx="44" ry="7" className="ill-f-shd" opacity="0.45" />
          <path d="M116 254 L110 284 H116 L122 254 Z" className="ill-f-wshd" />
          <path d="M168 254 L174 284 H168 L162 254 Z" className="ill-f-wshd" />
          <path d="M104 188 C104 176 118 176 122 188 L128 232 H178 C184 232 186 242 182 254 H112 A8 8 0 0 1 104 246 Z" className="ill-f-mid" />
          <path d="M104 188 C104 178 114 177 118 184 L122 232 H112 A8 8 0 0 1 104 224 Z" className="ill-f-shade" />
          <rect x="122" y="226" width="60" height="16" rx="7" className="ill-f-wlit" />
          <path d="M124 236 H180 A5 5 0 0 1 175 242 H129 A5 5 0 0 1 124 236 Z" className="ill-f-wmid" />
        </g>
        <g className="ill-anim-chair-r">
          <ellipse cx="298" cy="284" rx="44" ry="7" className="ill-f-shd" opacity="0.45" />
          <path d="M326 254 L332 284 H326 L320 254 Z" className="ill-f-wshd" />
          <path d="M274 254 L268 284 H274 L280 254 Z" className="ill-f-wshd" />
          <path d="M338 188 C338 176 324 176 320 188 L314 232 H264 C258 232 256 242 260 254 H330 A8 8 0 0 0 338 246 Z" className="ill-f-mid" />
          <path d="M338 188 C338 178 328 177 324 184 L320 232 H330 A8 8 0 0 0 338 224 Z" className="ill-f-shade" />
          <path d="M300 202 C308 196 318 200 318 212 L314 228 H294 Z" className="ill-f-acc" />
          <path d="M310 200 C316 202 318 207 318 212 L314 228 H306 Z" className="ill-f-accd" opacity="0.4" />
          <rect x="260" y="226" width="60" height="16" rx="7" className="ill-f-wlit" />
          <path d="M262 236 H318 A5 5 0 0 1 313 242 H267 A5 5 0 0 1 262 236 Z" className="ill-f-wmid" />
        </g>
        <g className="ill-anim-sub">
          <ellipse cx="221" cy="284" rx="22" ry="4.5" className="ill-f-shd" opacity="0.45" />
          <rect x="218" y="242" width="6" height="40" className="ill-f-wshd" />
          <ellipse cx="221" cy="282" rx="16" ry="3.5" className="ill-f-wmid" />
          <rect x="193" y="234" width="56" height="9" rx="4.5" className="ill-f-wlit" />
          <rect x="195" y="239" width="52" height="4" rx="2" className="ill-f-wmid" />
          <SymMug x="198" y="212" width="22" height="22" />
          <rect x="224" y="222" width="18" height="12" rx="2.5" className="ill-f-paper" />
          <path d="M231 222 C231 215 236 214 238 218 C236 219 235 221 235 222 Z" className="ill-f-paper2" />
        </g>
      </g>
      <g>
        <SymPlanter x="352" y="204" width="58" height="82" />
        <g className="ill-anim-person">
          <path d="M132 162 C134 148 152 148 154 162 C155 171 148 179 141 179 C134 179 131 171 132 162 Z" className="ill-f-wlit" />
          <path d="M128 164 C126 150 144 144 153 154 C147 153 139 156 135 163 C133 167 130 168 128 164 Z" className="ill-f-hair" />
          <circle cx="127" cy="158" r="5.5" className="ill-f-hair" />
          <path d="M124 228 C122 202 128 184 142 184 C154 184 162 195 166 214 L184 218 L182 228 Z" className="ill-f-flit" />
          <path d="M124 228 C122 206 126 190 136 186 C134 200 135 214 138 228 Z" className="ill-f-fshd" />
          <path d="M154 226 H182 C190 226 194 232 194 242 L192 276 H181 L179 242 H154 Z" className="ill-f-fshd" />
          <ellipse cx="189" cy="278" rx="9" ry="4" className="ill-f-hair" />
          <path d="M144 198 L166 216 L160 222 L138 206 Z" className="ill-f-fshd" />
          <circle cx="166" cy="217" r="4.5" className="ill-f-wlit" />
          <path d="M160 212 L184 206 L186 219 L162 224 Z" className="ill-f-paper" />
        </g>
      </g>
      <g>
        <line x1="50" y1="242" x2="78" y2="242" className="ill-d2" />
        <line x1="50" y1="250" x2="72" y2="250" className="ill-d2" />
      </g>
      <g>
        <circle cx="220" cy="76" r="5" className="ill-f-acc" opacity="0.8" />
      </g>
      <g>
        <g className="ill-anim-accent">
          <polygon points="324,120 356,120 378,214 298,214" className="ill-f-accs" opacity="0.34" />
        </g>
      </g>
    </>
  );
}

function PricingScene() {
  return (
    <>
      <g>
        <rect x="18" y="18" width="404" height="252" rx="20" className="ill-f-wall" />
        <path d="M18 270 H422 V298 A18 18 0 0 1 404 316 H36 A18 18 0 0 1 18 298 Z" className="ill-f-floor" />
        <polygon points="84,22 214,22 330,270 154,270" className="ill-f-beam" opacity="0.42" />
      </g>
      <g>
        <rect x="18" y="264" width="404" height="6" className="ill-f-shade" />
        <ellipse cx="220" cy="296" rx="152" ry="12" className="ill-f-shd" opacity="0.32" />
      </g>
      <g>
        <polygon points="62,248 378,248 388,260 72,260" className="ill-f-shd" opacity="0.45" />
        <rect x="92" y="250" width="10" height="44" rx="2" className="ill-f-wshd" />
        <rect x="338" y="250" width="10" height="44" rx="2" className="ill-f-wshd" />
        <rect x="56" y="238" width="328" height="12" rx="4" className="ill-f-wlit" />
        <rect x="58" y="246" width="324" height="5" rx="2" className="ill-f-wmid" />
      </g>
      <g>
        <rect x="74" y="114" width="84" height="124" rx="9" className="ill-f-shd" opacity="0.3" />
        <rect x="68" y="108" width="84" height="124" rx="9" className="ill-f-mid" />
        <path d="M142 108 H143 A9 9 0 0 1 152 117 V223 A9 9 0 0 1 143 232 H142 Z" className="ill-f-shade" />
        <rect x="80" y="122" width="38" height="8" rx="4" className="ill-f-lit" />
        <rect x="80" y="204" width="60" height="14" rx="5" className="ill-f-shade" />
        <rect x="294" y="102" width="84" height="136" rx="9" className="ill-f-shd" opacity="0.3" />
        <rect x="288" y="96" width="84" height="136" rx="9" className="ill-f-mid" />
        <path d="M362 96 H363 A9 9 0 0 1 372 105 V223 A9 9 0 0 1 363 232 H362 Z" className="ill-f-shade" />
        <rect x="300" y="110" width="46" height="8" rx="4" className="ill-f-lit" />
        <rect x="300" y="204" width="60" height="14" rx="5" className="ill-f-shade" />
        <g className="ill-anim-plan-focus">
          <rect x="172" y="68" width="108" height="168" rx="12" className="ill-f-shd" opacity="0.4" />
          <rect x="166" y="62" width="108" height="168" rx="12" className="ill-f-paper" />
          <path d="M264 62 H262 A12 12 0 0 1 274 74 V218 A12 12 0 0 1 262 230 H264 Z" className="ill-f-paper2" />
          <path d="M166 74 A12 12 0 0 1 178 62 H262 A12 12 0 0 1 274 74 V90 H166 Z" className="ill-f-acc" />
          <rect x="184" y="196" width="72" height="20" rx="6" className="ill-f-acc" />
        </g>
      </g>
      <g>
        <rect x="80" y="144" width="54" height="4" rx="2" className="ill-f-lit" />
        <rect x="80" y="158" width="44" height="3.5" rx="1.75" className="ill-f-flit" />
        <rect x="80" y="171" width="48" height="3.5" rx="1.75" className="ill-f-flit" />
        <g className="ill-anim-plan-focus">
          <rect x="200" y="110" width="56" height="5" rx="2.5" className="ill-f-mid" />
          <rect x="200" y="130" width="50" height="4" rx="2" className="ill-f-flit" />
          <rect x="200" y="148" width="54" height="4" rx="2" className="ill-f-flit" />
          <rect x="200" y="166" width="42" height="4" rx="2" className="ill-f-flit" />
          <rect x="196" y="74" width="48" height="4.5" rx="2" className="ill-f-acci" />
        </g>
        <rect x="300" y="134" width="54" height="4" rx="2" className="ill-f-lit" />
        <rect x="300" y="148" width="46" height="3.5" rx="1.75" className="ill-f-flit" />
        <rect x="300" y="161" width="50" height="3.5" rx="1.75" className="ill-f-flit" />
        <rect x="300" y="174" width="40" height="3.5" rx="1.75" className="ill-f-flit" />
      </g>
      <g>
        <g className="ill-anim-plan-focus">
          <circle cx="188" cy="112" r="4" className="ill-f-acc" />
          <circle cx="188" cy="132" r="4" className="ill-f-acc" />
          <circle cx="188" cy="150" r="4" className="ill-f-acc" />
          <circle cx="188" cy="168" r="4" className="ill-f-acc" />
        </g>
      </g>
      <g>
        <rect x="128" y="274" width="76" height="16" rx="4" className="ill-f-wmid" />
        <rect x="134" y="266" width="64" height="10" rx="3" className="ill-f-wlit" />
        <rect x="220" y="278" width="84" height="12" rx="3" className="ill-f-mid" />
      </g>
      <g>
        <g className="ill-anim-plan-focus">
          <rect x="160" y="56" width="120" height="180" rx="16" className="ill-d-acc" opacity="0.28" />
        </g>
      </g>
    </>
  );
}

function DashboardScene() {
  return (
    <>
      <g>
        <rect x="18" y="18" width="404" height="252" rx="20" className="ill-f-wall" />
        <path d="M18 270 H422 V298 A18 18 0 0 1 404 316 H36 A18 18 0 0 1 18 298 Z" className="ill-f-floor" />
        <polygon points="48,26 168,26 286,270 116,270" className="ill-f-beam" opacity="0.46" />
      </g>
      <g>
        <rect x="18" y="264" width="404" height="6" className="ill-f-shade" />
        <ellipse cx="220" cy="296" rx="154" ry="13" className="ill-f-shd" opacity="0.35" />
      </g>
      <g>
        <polygon points="46,242 394,242 402,254 56,254" className="ill-f-shd" opacity="0.45" />
        <rect x="70" y="242" width="12" height="52" rx="2" className="ill-f-wshd" />
        <rect x="358" y="242" width="12" height="52" rx="2" className="ill-f-wshd" />
        <rect x="44" y="232" width="352" height="11" rx="4" className="ill-f-wlit" />
        <rect x="46" y="239" width="348" height="4.5" rx="2" className="ill-f-wmid" />
        <g className="ill-anim-hero">
          <rect x="96" y="64" width="224" height="142" rx="12" className="ill-f-shd" opacity="0.38" />
          <rect x="90" y="58" width="224" height="142" rx="12" className="ill-f-mid" />
          <rect x="98" y="66" width="208" height="122" rx="6" className="ill-f-wall" />
          <path d="M188 200 L182 232 H222 L216 200 Z" className="ill-f-shade" />
          <rect x="166" y="227" width="72" height="6" rx="3" className="ill-f-lit" />
        </g>
      </g>
      <g>
        <g className="ill-anim-w1">
          <rect x="104" y="72" width="38" height="110" rx="4" className="ill-f-shade" />
          <rect x="110" y="80" width="26" height="10" rx="3" className="ill-f-acc" />
          <rect x="110" y="96" width="26" height="6" rx="2" className="ill-f-mid" />
          <rect x="110" y="108" width="20" height="6" rx="2" className="ill-f-mid" />
          <rect x="110" y="120" width="24" height="6" rx="2" className="ill-f-mid" />
        </g>
        <g className="ill-anim-w2">
          <rect x="148" y="72" width="48" height="42" rx="5" className="ill-f-mid" />
          <rect x="202" y="72" width="48" height="42" rx="5" className="ill-f-mid" />
          <rect x="256" y="72" width="44" height="42" rx="5" className="ill-f-accs" />
        </g>
        <g className="ill-anim-w3">
          <rect x="148" y="120" width="96" height="62" rx="5" className="ill-f-mid" />
          <rect x="250" y="120" width="50" height="62" rx="5" className="ill-f-mid" />
          <path d="M158 170 C172 164 180 144 196 148 C210 152 220 132 234 134 L234 174 L158 174 Z" className="ill-f-accs" opacity="0.65" />
          <path d="M158 170 C172 164 180 144 196 148 C210 152 220 132 234 134" className="ill-d-acc" />
        </g>
        <g className="ill-anim-sub">
          <rect x="330" y="156" width="44" height="64" rx="6" className="ill-f-mid" />
          <rect x="335" y="162" width="34" height="50" rx="3" className="ill-f-paper" />
          <rect x="340" y="168" width="24" height="14" rx="2.5" className="ill-f-accs" />
          <rect x="340" y="188" width="22" height="3.5" rx="1.5" className="ill-f-mid" />
          <rect x="340" y="196" width="16" height="3.5" rx="1.5" className="ill-f-paper2" />
          <path d="M348 220 L344 232 H360 L356 220 Z" className="ill-f-shade" />
        </g>
      </g>
      <g>
        <rect x="155" y="84" width="28" height="4.5" rx="2" className="ill-f-lit" />
        <rect x="155" y="95" width="20" height="3.5" rx="1.5" className="ill-f-flit" />
        <rect x="209" y="84" width="28" height="4.5" rx="2" className="ill-f-lit" />
        <rect x="209" y="95" width="22" height="3.5" rx="1.5" className="ill-f-flit" />
        <rect x="257" y="132" width="36" height="4" rx="2" className="ill-f-lit" />
        <rect x="257" y="144" width="30" height="3.5" rx="1.5" className="ill-f-flit" />
        <rect x="257" y="156" width="34" height="3.5" rx="1.5" className="ill-f-flit" />
      </g>
      <g>
        <g className="ill-anim-accent">
          <circle cx="234" cy="134" r="4.5" className="ill-f-acc" />
          <circle cx="278" cy="93" r="8" className="ill-f-acc" />
          <path d="M274.5 93 L277 95.5 L281.8 90.5" className="ill-d-acci" />
        </g>
      </g>
      <g>
        <SymMug x="54" y="208" width="24" height="24" />
        <g className="ill-anim-person">
          <ellipse cx="146" cy="212" rx="14" ry="15" className="ill-f-hair" />
          <path d="M138 224 H154 V234 H138 Z" className="ill-f-wmid" />
          <path d="M112 296 C114 252 124 234 146 234 C168 234 178 252 180 296 Z" className="ill-f-flit" />
          <path d="M148 234 C168 235 178 252 180 296 H152 C152 272 152 250 148 234 Z" className="ill-f-fshd" />
          <path d="M120 262 H172 A8 8 0 0 1 180 270 V296 H112 V270 A8 8 0 0 1 120 262 Z" className="ill-f-shade" opacity="0.72" />
        </g>
      </g>
      <g>
        <g className="ill-anim-accent">
          <circle cx="234" cy="134" r="9" className="ill-d-acc" opacity="0.35" />
        </g>
      </g>
    </>
  );
}

function CompleteScene() {
  return (
    <>
      <g>
        <rect x="18" y="18" width="404" height="252" rx="20" className="ill-f-wall" />
        <path d="M18 270 H422 V298 A18 18 0 0 1 404 316 H36 A18 18 0 0 1 18 298 Z" className="ill-f-floor" />
        <g className="ill-anim-glow">
          <polygon points="154,270 262,270 326,310 108,310" className="ill-f-accs" opacity="0.55" />
        </g>
      </g>
      <g>
        <rect x="18" y="264" width="404" height="6" className="ill-f-shade" />
        <ellipse cx="212" cy="286" rx="76" ry="7" className="ill-f-wmid" opacity="0.4" />
      </g>
      <g>
        <path d="M104 270 V116 A108 78 0 0 1 320 116 V270 Z" className="ill-f-mid" />
        <path d="M292 84 A108 78 0 0 1 320 116 V270 H298 V116 C298 103 296 92 292 84 Z" className="ill-f-shade" />
        <path d="M150 270 V136 A62 48 0 0 1 274 136 V270 Z" className="ill-f-accs" />
        <rect x="192" y="150" width="40" height="22" rx="4" className="ill-f-paper" opacity="0.9" />
        <rect x="197" y="155" width="10" height="12" rx="2" className="ill-f-acc" />
        <rect x="211" y="158" width="16" height="3" rx="1.5" className="ill-f-mid" />
        <rect x="211" y="164" width="12" height="2.5" rx="1" className="ill-f-flit" />
        <path d="M214 236 C214 226 226 226 228 236 V254 H254 V266 H214 Z" className="ill-f-wlit" />
        <rect x="220" y="250" width="32" height="10" rx="4" className="ill-f-wmid" />
        <rect x="188" y="254" width="24" height="5" rx="2" className="ill-f-wlit" />
        <rect x="198" y="259" width="4" height="11" className="ill-f-wshd" />
      </g>
      <g>
        <g className="ill-anim-door">
          <polygon points="150,136 188,150 188,256 150,270" className="ill-f-lit" />
          <polygon points="180,147 188,150 188,256 180,259" className="ill-f-shade" />
          <circle cx="176" cy="208" r="3.5" className="ill-f-wlit" />
        </g>
        <g className="ill-anim-hero">
          <ellipse cx="352" cy="276" rx="14" ry="3.5" className="ill-f-shd" opacity="0.45" />
          <rect x="349" y="148" width="5" height="128" rx="2" className="ill-f-shade" />
          <rect x="349" y="156" width="46" height="4" rx="2" className="ill-f-lit" />
          <rect x="357" y="164" width="46" height="34" rx="6" className="ill-f-paper" />
          <rect x="363" y="170" width="12" height="22" rx="3" className="ill-f-acc" />
        </g>
      </g>
      <g>
        <SymPlanter x="34" y="202" width="58" height="82" />
        <g className="ill-anim-person">
          <ellipse cx="282" cy="276" rx="20" ry="4.5" className="ill-f-shd" opacity="0.45" />
          <path d="M270 170 C271 157 290 157 291 170 C292 179 286 186 280 186 C274 186 269 179 270 170 Z" className="ill-f-wlit" />
          <path d="M268 170 C268 156 287 152 293 163 C295 168 294 173 291 175 C289 166 280 164 273 167 Z" className="ill-f-hair" />
          <rect x="276" y="184" width="8" height="8" className="ill-f-wmid" />
          <path d="M260 274 L264 206 C266 194 272 190 281 190 C291 190 298 196 300 212 L304 274 Z" className="ill-f-flit" />
          <path d="M283 190 C292 191 298 197 300 212 L304 274 H284 C285 246 285 216 283 190 Z" className="ill-f-fshd" />
          <path d="M266 202 C254 208 244 206 236 199 L242 192 C249 197 256 198 266 193 Z" className="ill-f-flit" />
          <circle cx="235" cy="194" r="4.5" className="ill-f-wlit" />
        </g>
      </g>
      <g>
        <rect x="379" y="174" width="18" height="4" rx="2" className="ill-f-mid" />
        <rect x="379" y="183" width="13" height="3" rx="1.5" className="ill-f-flit" />
      </g>
      <g>
        <g className="ill-anim-accent">
          <SymCheck x="196" y="28" width="32" height="32" />
        </g>
      </g>
      <g>
        <g className="ill-anim-accent">
          <line x1="212" y1="20" x2="212" y2="12" className="ill-d-acc" />
          <line x1="184" y1="30" x2="177" y2="23" className="ill-d-acc" />
          <line x1="240" y1="30" x2="247" y2="23" className="ill-d-acc" />
        </g>
      </g>
    </>
  );
}

export const ONBOARDING_ILLUSTRATION_SCENES: Record<number, ComponentType> = {
  1: BasicScene,
  2: BusinessLegalScene,
  3: BusinessTypeScene,
  4: PricingScene,
  5: DashboardScene,
  6: CompleteScene,
};

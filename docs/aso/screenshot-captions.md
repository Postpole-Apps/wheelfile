# Wheelfile — screenshot captions (en-US)

Eight caption lines for the English Play listing, in suggested order. Each caption is 40 characters or fewer, counted with Python `len()` on the exact NFC string inside the code block. None use the brand name, so a Wheelfile → Gearfile swap does not change these lines.

Visual briefs follow spec §3.3 (garage with two vehicles; fill-up form; economy chart; reminders/documents; import result; EV charging log) plus two extra frames the MVP also ships: the Pro PDF report, and the privacy / no-account message. **No competitor names, logos or file-format badges on any graphic.** No prices, star ratings, connectivity claims, "no ads" or "ad-free". Prefer a clean (ads-hidden) frame on list screens so the listing does not depend on live ad creatives; forms, import, export preview and the "how calculated" sheet have no ads in the spec anyway.

Use global, neutral examples in the UI: "fuel" and "fill-up" rather than "gas"; show kilometers or an obvious unit control, or prepare a miles variant for the US storefront without putting "MPG" in the caption; reminders should use "Inspection", "Insurance" or "Oil change", not only a UK "MOT".

## 1. Garage (24/40)

```
Your garage, at a glance
```

**Visual brief:** The Garage screen with two vehicles (for example a petrol or diesel car and an electric car or motorbike), showing last economy and cost-per-distance cards. Units visible. No competitor names. Keep the frame clean of banner ads.

## 2. Fill-up (24/40)

```
Log a fill-up in seconds
```

**Visual brief:** The fill-up form (this screen has no ads). Fields for odometer, volume and cost, with any two of price / total / volume completed and the third calculated. Full-tank toggle on. Last odometer reading shown as a hint. Neutral station/note optional and empty is fine.

## 3. Economy (23/40)

```
Fuel economy, explained
```

**Visual brief:** The economy-over-time chart on Reports or the vehicle screen, with units visible (L/100km, km/L, or a miles display — not in the caption). Include or peek the "How is this calculated?" sheet so the explainable full-to-full method is visible. 12-month window is the free-tier truth; do not imply all-time history unless this is clearly a Pro frame.

## 4. Reminders and documents (30/40)

```
Service and document reminders
```

**Visual brief:** Reminders list and/or the document vault for one vehicle: an upcoming oil change (date or odometer) and an insurance or inspection expiry. Use globally readable labels, not a single-country preset name as the only example. No ads required on the reminder form; a documents-list frame should stay clean of banners.

## 5. Import (28/40)

```
Import your existing history
```

**Visual brief:** The import result screen, using the spec example: "Imported 312 fill-ups, 41 services; skipped 3 duplicates" (and, if space, a "couldn't be read" row). **Do not name or show Fuelio, Drivvo, aCar, Simply Auto, or any other app.** No logos, no "imported from …" badge. This screen has no ads.

## 6. EV charging (18/40)

```
Log EV charges too
```

**Visual brief:** A charge form or an EV vehicle history: kWh added, cost, optional charger type (Home / AC public / DC fast) and optional battery percentage. Same calm form pattern as the fill-up screen. No ads on the form.

## 7. PDF report, Pro (25/40)

```
PDF service history (Pro)
```

**Visual brief:** On-device PDF preview of the vehicle history / resale report: vehicle details, service history, a costs summary, an economy chart, optional attachments index. This is a Pro feature, so the caption says so. No ads in the export preview (spec §2.8, §5.2). No prices. No competitor names.

## 8. Privacy (35/40)

```
Your data is stored on your device.
```

**Visual brief:** Welcome / About / a short privacy frame that also supports "No account needed." Do not use any connectivity claim (the banned words in the studio copy rules, "no internet" or "without data"). Do not claim cloud sync. If this frame is a Settings transfer note instead, the on-screen text should follow spec §2.8: Android's phone-to-phone transfer brings vehicles, logs and attachments along; keep a backup file too.

## Translated captions (de-DE, fr-FR, es-ES, it-IT, pt-BR, ja-JP)

**NEEDS NATIVE REVIEW.** Each language has the same eight captions for the same eight screens, in the same order and with the same visual briefs as the English set above. They are written for the language, not translated word for word. Each caption is 40 characters or fewer, counted with Python `len()` on the exact NFC string inside the code block, and the count is next to the number. `es-ES` is the Spanish base; `es-419` can reuse it. The same copy rules apply: no brand name, no prices, no competitor names, no connectivity, cloud or multi-device wording. `AsoLimitsTest` checks these limits and the banned wording.

### de-DE

#### 1 (28/40)

```
Deine Garage auf einen Blick
```

#### 2 (27/40)

```
Tanken in Sekunden erfassen
```

#### 3 (31/40)

```
Verbrauch, verständlich erklärt
```

#### 4 (33/40)

```
Service- und Dokumenterinnerungen
```

#### 5 (31/40)

```
Vorhandene Historie importieren
```

#### 6 (26/40)

```
Auch Ladevorgänge erfassen
```

#### 7 (25/40)

```
PDF-Servicehistorie (Pro)
```

#### 8 (37/40)

```
Deine Daten bleiben auf deinem Gerät.
```

### fr-FR

#### 1 (29/40)

```
Votre garage en un coup d'œil
```

#### 2 (35/40)

```
Notez un plein en quelques secondes
```

#### 3 (23/40)

```
Consommation, expliquée
```

#### 4 (35/40)

```
Rappels d'entretien et de documents
```

#### 5 (34/40)

```
Importez votre historique existant
```

#### 6 (25/40)

```
Notez aussi vos recharges
```

#### 7 (32/40)

```
Historique d'entretien PDF (Pro)
```

#### 8 (39/40)

```
Vos données restent sur votre appareil.
```

### es-ES

#### 1 (24/40)

```
Tu garaje, de un vistazo
```

#### 2 (33/40)

```
Registra un repostaje en segundos
```

#### 3 (23/40)

```
Consumo, bien explicado
```

#### 4 (38/40)

```
Recordatorios de servicio y documentos
```

#### 5 (27/40)

```
Importa tu historial actual
```

#### 6 (27/40)

```
Registra también las cargas
```

#### 7 (22/40)

```
Historial en PDF (Pro)
```

#### 8 (38/40)

```
Tus datos se quedan en tu dispositivo.
```

### it-IT

#### 1 (30/40)

```
Il tuo garage a colpo d'occhio
```

#### 2 (32/40)

```
Un rifornimento in pochi secondi
```

#### 3 (22/40)

```
Consumi, spiegati bene
```

#### 4 (38/40)

```
Promemoria di manutenzione e documenti
```

#### 5 (25/40)

```
Importa la tua cronologia
```

#### 6 (27/40)

```
Registra anche le ricariche
```

#### 7 (34/40)

```
Storico PDF degli interventi (Pro)
```

#### 8 (40/40)

```
I tuoi dati restano sul tuo dispositivo.
```

### pt-BR

#### 1 (31/40)

```
Sua garagem num piscar de olhos
```

#### 2 (32/40)

```
Registre um abastecimento rápido
```

#### 3 (22/40)

```
Consumo, bem explicado
```

#### 4 (33/40)

```
Lembretes de serviço e documentos
```

#### 5 (27/40)

```
Importe seu histórico atual
```

#### 6 (27/40)

```
Registre também as recargas
```

#### 7 (22/40)

```
Histórico em PDF (Pro)
```

#### 8 (36/40)

```
Seus dados ficam no seu dispositivo.
```

### ja-JP

#### 1 (12/40)

```
あなたのガレージを一目で
```

#### 2 (9/40)

```
給油をすばやく記録
```

#### 3 (11/40)

```
燃費の計算方法がわかる
```

#### 4 (12/40)

```
整備と書類のリマインダー
```

#### 5 (12/40)

```
これまでの履歴を取り込み
```

#### 6 (8/40)

```
EVの充電も記録
```

#### 7 (12/40)

```
PDF整備履歴（Pro）
```

#### 8 (20/40)

```
データはお使いのデバイスに保存されます。
```

## Order and counts (Python `len()`, NFC)

English captions and the screen each one belongs to. The count columns on the right give the length of the same caption in each language (all limits are 40).

| # | Caption (en-US) | Chars | de | fr | es | it | pt-BR | ja | Screen (spec) |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Your garage, at a glance | 24/40 | 28 | 29 | 24 | 30 | 31 | 12 | S2 Garage (§3.3 item 1) |
| 2 | Log a fill-up in seconds | 24/40 | 27 | 35 | 33 | 32 | 32 | 9 | S6 Fill-up form (§3.3 item 2) |
| 3 | Fuel economy, explained | 23/40 | 31 | 23 | 23 | 22 | 22 | 11 | S13 Reports / vehicle cards (§3.3 item 3) |
| 4 | Service and document reminders | 30/40 | 33 | 35 | 38 | 38 | 33 | 12 | S9 Reminders, S11 Documents (§3.3 item 4) |
| 5 | Import your existing history | 28/40 | 31 | 34 | 27 | 25 | 27 | 12 | S14 Import result (§3.3 item 5) |
| 6 | Log EV charges too | 18/40 | 26 | 25 | 27 | 27 | 27 | 8 | S6 Charge form or EV history (§3.3 item 6) |
| 7 | PDF service history (Pro) | 25/40 | 25 | 32 | 22 | 34 | 22 | 12 | S16 PDF preview (extra; Pro, §2.8) |
| 8 | Your data is stored on your device. | 35/40 | 37 | 39 | 38 | 40 | 36 | 20 | Welcome / About (extra; §2.1, §6.2) |

The first six match the screenshot set asked for in spec §3.3. Frames 7 and 8 are optional extras if Play has room; if the set must be cut to six, drop 7 and 8 first, or swap 7 in for 3 if the PDF is the Pro story we want to lead with later.

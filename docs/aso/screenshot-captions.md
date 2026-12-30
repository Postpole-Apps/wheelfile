# Wheelfile — screenshot captions (en-US, with de-DE, fr-FR, es-ES, it-IT, pt-BR and ja-JP below)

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

## Captions in the shipped languages

**NEEDS NATIVE REVIEW.** The sections below carry the same eight captions, for the same eight screens and in the same order, in German, French, Spanish, Italian, Brazilian Portuguese and Japanese. They are written for each language, not translated word for word, and no native speaker has read them yet. A native pass is needed before the owner uploads any of them to Play Console. The visual briefs above apply unchanged to every language. Each caption is 40 characters or fewer (Python `len()`, NFC), none uses the brand name, and the same rules apply as for English: no prices, no competitor names, no connectivity claims, and no "cloud", "sync" or "multi-device" wording. `AsoLimitsTest` checks the limit, the counts in the headings and the banned wording. Spanish is Spain Spanish; `es-419` can reuse it.

### de-DE

#### 1. Garage (28/40)

```
Deine Garage auf einen Blick
```

#### 2. Fill-up (27/40)

```
Tanken in Sekunden erfassen
```

#### 3. Economy (30/40)

```
Verbrauch verständlich erklärt
```

#### 4. Reminders and documents (34/40)

```
Service- und Dokument-Erinnerungen
```

#### 5. Import (30/40)

```
Bisherige Historie importieren
```

#### 6. EV charging (29/40)

```
Auch E-Auto-Ladungen erfassen
```

#### 7. PDF report, Pro (25/40)

```
PDF-Servicehistorie (Pro)
```

#### 8. Privacy (37/40)

```
Deine Daten bleiben auf deinem Gerät.
```

### fr-FR

#### 1. Garage (29/40)

```
Votre garage en un coup d'œil
```

#### 2. Fill-up (34/40)

```
Un plein noté en quelques secondes
```

#### 3. Economy (23/40)

```
Consommation, expliquée
```

#### 4. Reminders and documents (35/40)

```
Rappels d'entretien et de documents
```

#### 5. Import (34/40)

```
Importez votre historique existant
```

#### 6. EV charging (25/40)

```
Notez aussi vos recharges
```

#### 7. PDF report, Pro (32/40)

```
Historique d'entretien PDF (Pro)
```

#### 8. Privacy (39/40)

```
Vos données restent sur votre appareil.
```

### es-ES

#### 1. Garage (24/40)

```
Tu garaje, de un vistazo
```

#### 2. Fill-up (33/40)

```
Registra un repostaje en segundos
```

#### 3. Economy (26/40)

```
El consumo, bien explicado
```

#### 4. Reminders and documents (31/40)

```
Avisos de servicio y documentos
```

#### 5. Import (30/40)

```
Importa tu historial existente
```

#### 6. EV charging (26/40)

```
Anota también las recargas
```

#### 7. PDF report, Pro (22/40)

```
Historial en PDF (Pro)
```

#### 8. Privacy (39/40)

```
Tus datos se guardan en tu dispositivo.
```

### it-IT

#### 1. Garage (30/40)

```
Il tuo garage a colpo d'occhio
```

#### 2. Fill-up (35/40)

```
Registra un rifornimento in secondi
```

#### 3. Economy (21/40)

```
Consumi spiegati bene
```

#### 4. Reminders and documents (37/40)

```
Promemoria per interventi e documenti
```

#### 5. Import (25/40)

```
Importa la tua cronologia
```

#### 6. EV charging (27/40)

```
Registra anche le ricariche
```

#### 7. PDF report, Pro (31/40)

```
Storico interventi in PDF (Pro)
```

#### 8. Privacy (33/40)

```
Dati salvati sul tuo dispositivo.
```

### pt-BR

#### 1. Garage (23/40)

```
Sua garagem num relance
```

#### 2. Fill-up (32/40)

```
Registre um abastecimento rápido
```

#### 3. Economy (21/40)

```
Consumo bem explicado
```

#### 4. Reminders and documents (33/40)

```
Lembretes de serviço e documentos
```

#### 5. Import (31/40)

```
Importe seu histórico existente
```

#### 6. EV charging (27/40)

```
Registre também as recargas
```

#### 7. PDF report, Pro (22/40)

```
Histórico em PDF (Pro)
```

#### 8. Privacy (36/40)

```
Seus dados ficam no seu dispositivo.
```

### ja-JP

#### 1. Garage (11/40)

```
ガレージをひと目で確認
```

#### 2. Fill-up (9/40)

```
給油の記録を数秒で
```

#### 3. Economy (11/40)

```
燃費の計算方法がわかる
```

#### 4. Reminders and documents (12/40)

```
点検・書類のリマインダー
```

#### 5. Import (12/40)

```
これまでの履歴を取り込み
```

#### 6. EV charging (8/40)

```
EVの充電も記録
```

#### 7. PDF report, Pro (13/40)

```
PDFの整備履歴（Pro）
```

#### 8. Privacy (20/40)

```
データはお使いのデバイスに保存されます。
```

## Order and counts (Python `len()`, NFC)

| # | Caption (en-US) | Chars | Screen (spec) |
|---|---|---|---|
| 1 | Your garage, at a glance | 24/40 | S2 Garage (§3.3 item 1) |
| 2 | Log a fill-up in seconds | 24/40 | S6 Fill-up form (§3.3 item 2) |
| 3 | Fuel economy, explained | 23/40 | S13 Reports / vehicle cards (§3.3 item 3) |
| 4 | Service and document reminders | 30/40 | S9 Reminders, S11 Documents (§3.3 item 4) |
| 5 | Import your existing history | 28/40 | S14 Import result (§3.3 item 5) |
| 6 | Log EV charges too | 18/40 | S6 Charge form or EV history (§3.3 item 6) |
| 7 | PDF service history (Pro) | 25/40 | S16 PDF preview (extra; Pro, §2.8) |
| 8 | Your data is stored on your device. | 35/40 | Welcome / About (extra; §2.1, §6.2) |

The same eight screens in every shipped language, with the character count of each caption (Python `len()`, NFC; limit 40). The captions themselves are in the language sections above. Every language is in the same order, so frame N is the same screen everywhere.

| # | en-US | de-DE | fr-FR | es-ES | it-IT | pt-BR | ja-JP |
|---|---|---|---|---|---|---|---|
| 1 | 24 | 28 | 29 | 24 | 30 | 23 | 11 |
| 2 | 24 | 27 | 34 | 33 | 35 | 32 | 9 |
| 3 | 23 | 30 | 23 | 26 | 21 | 21 | 11 |
| 4 | 30 | 34 | 35 | 31 | 37 | 33 | 12 |
| 5 | 28 | 30 | 34 | 30 | 25 | 31 | 12 |
| 6 | 18 | 29 | 25 | 26 | 27 | 27 | 8 |
| 7 | 25 | 25 | 32 | 22 | 31 | 22 | 13 |
| 8 | 35 | 37 | 39 | 39 | 33 | 36 | 20 |

The first six match the screenshot set asked for in spec §3.3. Frames 7 and 8 are optional extras if Play has room; if the set must be cut to six, drop 7 and 8 first, or swap 7 in for 3 if the PDF is the Pro story we want to lead with later.

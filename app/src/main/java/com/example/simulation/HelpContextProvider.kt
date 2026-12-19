package com.example.simulation

object HelpContextProvider {

    val FULL_HELP_CONTEXT: String by lazy {
        """# Fluides — 2D Thermodynamic Fluid, Powder & Reaction Sandbox

**App version ${AppReleaseInfo.appVersionName}** — **${AppReleaseInfo.CURRENT_RELEASE_TITLE}**

> **How Fluides Works & Color Key:** Fluides is a 2D falling-sand, thermodynamic liquid, reactive powder, and chemical element sandbox. Draw, pour, heat, freeze, sort liquids by density, craft dry powders, and trigger chemical or nuclear reactions — **every material name in this Help menu is colored in its exact in-game simulation color.**

---

## 1. Quick Overview & Controls

### Main Menu (Welcome Home)
- **Start**: Launches straight into your active chamber (`Blank Page` by default on launch).
- **Saved Projects**: Browse all saved blueprints (shows live thumbnail preview, particle count, ambient temperature, gravity, and last saved time). Tap any card to load a clean copy of its saved blueprint state.
- **New Project**: Create a fresh blueprint from 6 starter templates (`Blank Chamber`, `Rocket Engine Nozzle`, `Hydrocarbon Density Tower`, `Magma vs. Cryo Boiler`, `Hypergolic Propellant Lab`, `Powder & Spark Lab`) with custom ambient temperature (`-150°C` to `200°C`) and gravity (`Earth 1G`, `Lunar 0.35G`, `Zero-G`, `Inverted -1G`).
- **Import / Export `.fluds` & Single Custom Items**: Share or back up any project as `.fluds`, and export or import any custom fluid (`.fludsfuel`) or custom powder mix (`.fludspowder`) singly via the system file picker (no extra permissions needed).
- **Settings & Full App Metadata Backup**: Open **Settings** on the Main Menu to export or restore all app metadata in one `.fludsbackup` file (saved projects, custom fluids, custom powder mixes, saved scripts, block colors, and mixer drafts).
- **Help**: Opens this complete in-game reference manual.
- **Copy Help Context**: Copies this complete reference manual to your clipboard.

### Sandbox Canvas & Bottom Dock Controls
- **Pen**: Tap or drag on the `162 × 264` grid (`324 × 528` crisp 2x render) to draw walls or pour fluids, powders, and elements directly—liquids, powders, and walls replace gases, liquids, and powders underneath without cutting through existing solid walls, while flames go inside any material to heat, melt, ignite, or boil it.
- **Eraser**: Remove materials cell-by-cell.
- **Probe**: Tap any cell to inspect its exact material, live temperature (`°C`), `Flameability XX/YY` (if flammable), and burning status.
- **Tap (Yellow Tap Icon)**: Pick any fluid or powder and draw a yellow Tap valve that continuously releases that fluid or powder from itself until erased.
- **Brush Size (`1/50` to `50/50`)**: Discrete 50-step slider scaling from `250 mL` (single drop) up to `50.0L` (wide pour), shown as level + volume (e.g. `30/50`).
- **Quick Category Filter**: Dropdown next to the quick strip filters materials by `All Lists`, `Elements & Nuclear`, `Base Powders`, `Craft Powders`, `Fuels & Oils`, `Oxidisers`, `Corrosive Liquids`, `Coolants`, `Fire & Sparks`, `Solids`, `Machines & Electric`, or `Custom Fuels`.
- **All (Material Palette)**: Opens the full 121-item sheet with category filter chips, `Flameability XX/YY` badges, concrete color / exploder sliders, search bar, and Info buttons. Tapping an item keeps the menu open so you can browse freely—swipe down to close.
- **Quick Shortcuts Row (`Water`, `Wall`, `Flame`, `Mix`)**: Instant 1-tap shortcuts to `Water`, `Brick Wall`, `Flame`, and `Auto Powder Mix`, plus contextual **Color** / **Tune** buttons when `Solid Concrete` or `Exploder Block` is active.
- **Info & Clear**: Inspect the selected material's full thermodynamic profile, or wipe the live chamber cleanly.

### Top Bar & 3-Dot Lab Menu
- **Save & Save As (`Save` icon)**: Blueprints **never** overwrite automatically while you play, mix, or exit. Tap **Save** to overwrite the open blueprint with your current canvas, or tap **Save As...** to enter a new name and save it as a separate blueprint without modifying the original.
- **Live FPS Readout (`Max 120 FPS`)**: Displays real-time frame rate (`0–120 FPS`) in the top bar while running, backed by active-row wake skipping and pooled particle updates.
- **Play / Pause & Speed**: Tap the speed chip (`1x` / `2x`) or long-press for `0.5x`, `1x`, `2x`, `3x`, `4x`. When paused, **Step 1 Frame** advances a single physics tick.
- **Auto-Pour Fluids (mL)**: Dispense exact mL/L volumes of multiple liquids in **Pre-Blended** or **Sequential Drop** mode.
- **Auto Powder Mix (Recipes & Custom Mixes)**: Select any of the 11 built-in recipes or tap **+ Custom Mix** to pick any dry powders, adjust exact **per-powder grain quantities**, scale batch totals (`20–1,200` grains), switch between **Craft**, **Raw**, or **Pocketed** (scatters non-clumping `2–5` grain pockets inside a slow-burning carrier), and save or delete your own powder mixes.
- **Alkali Vapor Trigger Toggle**: Toggle moisture-vapor sensitivity for `Solid Sodium`, `Solid Potassium`, and `Sodium` via **Main Menu → Settings** or the in-lab **3-Dot Menu** (`Water` and `Heavy Brine` liquid contact still blasts immediately either way).
- **Custom Fluid Designer**: Customize Slots `A–D` or tap **+ New Fluid** to create additional live custom fluids (up to 25 simultaneous blends), pick a **Base Oil / Fluid** preset, tune exact **`Flameability XX/YY`** (`01–99`) sliders/steppers with live `YY → °C` flash readout, density, viscosity, boiling/freezing/auto-ignition/peak/spawn temperatures (`500–3,200°C`), heat capacity, thermal conductivity, flame color (`0–8`), miscibility, smoke, oxidiser, and propellant properties.
- **Fluides Script (Code Editor)**: Write declarative multi-block scripts (`@typ.Powder.`, `@typ.FluidMix.`, `@typ.Fluid.`, `@typ.Tap.`, `@typ.Solid.`) with live syntax highlighting, cursor-aware **Material Key Autocomplete** (`h2o2`, `sulfuric_acid`, etc.), `L`/`ml`/`g`/`%` units, and persistent saved scripts.
- **IR Thermal Vision**: Switches rendering to a live temperature heatmap (`-269°C` deep violet/blue up to `2,950°C+` white-hot).
- **Phone Tilt Gravity**: Uses smoothed accelerometer vectors to rotate full 2D gravity toward any angle as you tilt your phone—liquids pour, powders slide, and hot gases/vapors rise strictly opposite the active gravity vector.
- **Pages Manager / Rename & Edit / Main Menu**: Switch blueprints, edit ambient temperature/gravity, export `.fluds`, or return to the Main Menu without overwriting saved blueprints.

---

## 2. Understanding `Flameability XX/YY`

Every flammable fuel, solid, and reactive powder displays a four-digit **`Flameability XX/YY`** badge (`01`–`99` for both halves):

- **`XX` (Burn Speed, `01`–`99`)**: How fast the fuel consumes itself once lit.
  - `08–14`: Very slow heavy oils, silicone baths, and dense carbons (*Bunker Heavy Oil `08/33`*, *Coal Dust `10/44`*, *Diesel `12/30`*, *Solid Coal `14/47`*) — great for long-lasting burners.
  - `16–25`: Moderate to brisk fuels & solids (*Kerosene `16/28`*, *Methanol `18/25`*, *Petrol `21/20`*, *Wood Plank `23/43`*, *Sparkler Dust `24/40`*).
  - `26–52`: Rapid high-energy propellants & metal dusts (*Dragon Breath Dust `26/39`*, *Titanium Powder `30/48`*, *Hydrazine `33/28`*, *Magnesium Grain `35/59`*, *Aluminum Dust `42/71`*, *Hydrox `52/02`*).
  - `93–99`: Ultra-fast reactive bursts (*Blast Powder `93/40`*, *Flash Powder `99/39`*).
- **`YY` (Ignition Heat Needed, `01`–`99` → Flash Point `°C`)**: `YY` maps linearly to flash ignition threshold (`-260°C` at `YY 01` up to `833°C` at `YY 99`), while **Peak Burn Temp** (`500°C – 3,200°C`, slider or `@burn_temp:`) independently sets sustained flame temperature (for `1,700°C+` kiln/melting targets):
  - `YY 01–20` (`-260°C` to `-48°C`): Spark / Cryo-Instant — ignites instantly from any spark (*Hydrox `52/02`*, *Liquid Methane `27/07`*, *Liquid Propane `25/15`*, *Petrol `21/20`*).
  - `YY 21–35` (`-37°C` to `119°C`): Light Vapor / Warm Match — lights cleanly from flame contact (*Acetone `27/23`*, *Methanol `18/25`*, *Kerosene `16/28`*, *Tree Sap `16/33`*).
  - `YY 36–55` (`131°C` to `342°C`): Open Flame / Preheated — needs sustained flame (*Blast Powder `93/40`*, *Wood Plank `23/43`*, *Coal Dust `10/44`*, *Solid Coal `14/47`*, *Silicone Oil `11/53`*).
  - `YY 56–75` (`354°C` to `565°C`): Hot Torch / Ember Ignition — needs hot embers or torch (*Magnesium Grain `35/59`*, *Aluminum Dust `42/71`*).
  - `YY 76–99` (`577°C` to `833°C`): Extreme Torch Threshold — needs `Igniter Torch` or `Blue Plasma Flame` (*Thermite Powder `27/92`*).

---

## 3. Core Physics & Reaction Rules

1. **Pure 90° Vertical Drops & Axis-Separated Collisions**: Vertically dropped liquids and powders fall straight down (`90°`) with zero directional drift, accumulating sub-pixel velocity and sliding cleanly past angled corners without breaking apart in mid-air.
2. **Fast Calm Hydrostatic Pools**: Settled liquids fast-skip calm interior scans while leveling exposed surfaces bidirectionally flat without jitter or lag.
3. **Density Sorting & Two-Way Buoyancy**:
   - Denser liquids sink underneath lighter liquids (e.g., *Liquid Mercury `13.53`* → *Liquid Gallium `6.09`* → *Sulfuric Acid `1.84`* → *Nitric Acid `1.51`* → *Glycerin `1.26`* → *Heavy Brine `1.21`* → *Water `1.00`* → *Crude Oil `0.89`* → *Kerosene `0.81`* → *Acetone `0.78`* → *Petrol `0.74`* → *Liquid Propane `0.49`* → *Hydrox `0.35`* → *Superfluid Helium `0.125`*).
   - Lightweight powders (*Wood Sawdust `0.45`*, *Charcoal Dust `0.55`*, *Wood Ash `0.60`*) float upward through denser liquids like *Water* and *Heavy Brine*.
4. **Miscibility Groups (Mixing vs. Layering)**:
   - `HYDROCARBON` oils swirl and eddy-mix together cleanly.
   - `AQUEOUS` liquids blend together slowly.
   - `AMPHIPHILIC` fuels (*Methanol*, *Ethanol*, *Acetone*, and certain Custom Blends) mix with **both** hydrocarbons and water.
   - Immiscible liquids separate cleanly by density.
5. **Phase Changes, Slow Lava Cooling & Parent-Preserving Melting**:
   - **Subtle Water Vapor**: Exposed `Water` surfaces emit subtle gentle ambient vapor mist (`Steam` micro-wisps) that vanishes harmlessly into air or triggers moisture-sensitive `Solid Sodium`, `Solid Potassium`, and `Sodium` blasts when **Alkali Vapor Trigger** is enabled.
   - `Water` freezes to `Ice` (`≤ 0°C`) and boils to `Steam` (`≥ 100°C`); `Steam` cools back into falling `Water` (`≤ 96°C`).
   - `Dry Ice` sublimates directly into cold `Cryo Vapor` above `-62°C` with no water residue; `Liquid Nitrogen`, `Liquid Oxygen`, and `Superfluid Helium` also emit `Cryo Vapor` when warmed.
   - Buoyant gases (`Steam`, `Soot / Smoke`, `Cryo Vapor`, `Flame`) swirl naturally opposite the active 2D tilt-gravity vector and vent cleanly across open chamber borders instead of clumping on ceilings.
   - **Slow Magma-Stage Lava Cooling (`10s+` Liquid)**: `Lava` stays molten at ambient room temperature for over `10` seconds before gradually darkening and thickening into cooling magma (`< 810°C`) and eventually solidifying into `Basalt Wall` (`< 650°C`).
   - **Parent-Preserving Melting & Solidification**: Every metal and solid melts into its matching liquid (`Liquid Gallium`, `Mineral Oil`, `Molten Tin`, `Molten Metal`, or `Lava`) preserving its exact source identity and solidifies back into that **exact same material** upon cooling — `Solid Gallium` (`30°C`/`28°C`), `Paraffin Wax` (`58°C → Mineral Oil`), `Solid Potassium` (`63°C`/`58°C`), `Solid Sodium` (`98°C`/`92°C`), `Sodium` (`98°C`/`92°C`), `Lithium` (`180°C`/`172°C`), `Tin Powder` (`232°C`/`228°C`), `Lead Shield` (`328°C`/`320°C`), `Plutonium-239` (`640°C`/`628°C`), `Magnesium Grain` (`650°C`/`638°C`), `Aluminum Dust` (`660°C`/`648°C`), `Solid Aluminum` (`660°C`/`648°C`), `Radium-226` (`700°C`/`688°C`), `Solid Gold` (`1,064°C`/`1,045°C`), `Copper Pipe Wall` (`1,085°C`/`1,065°C`), `Uranium-235` (`1,132°C`/`1,115°C`), `Steel Conductor` (`1,370°C`/`1,345°C`), `Brick Wall` (`1,520°C`/`900°C`), `Solid Concrete` (`1,650°C`/`950°C`), `Obsidian` (`1,650°C`/`950°C`), `Solid Titanium` (`1,668°C`/`1,640°C`), `Lab Glass` (`1,850°C`/`1,100°C`), `Thermal Ceramic` (`2,500°C`/`1,450°C`), and `Basalt Wall` (`1,280°C`/`650°C`). Melted radioactive metals keep generating fission heat, sparks, and ionizing radiation while molten.
   - `Silica Sand` fuses into `Lab Glass` under extreme heat (`≥ 1,450°C`).
   - `Thermite Powder` and `Magnesium Grain` melt adjacent `Steel Conductor`, `Copper Pipe Wall`, `Lead Shield`, `Brick Wall`, `Solid Concrete`, `Solid Titanium`, and `Basalt Wall` into their exact molten liquid above `1,220°C`.
   - **Translucent Lab Vessels (`Lab Glass` & `Thermal Ceramic`)**: Both render with semi-transparent alpha-blended fills and subtle rim highlights so you can watch liquids, bubbles, and acid reactions clearly through sealed walls and kilns.
6. **Chemical, Nuclear & Pyrotechnic Rules**:
   - **Nuclear Fission, Radiation Particles & Lead Shielding**: Clustering `Uranium-235` (`2+` neighbors) or `Plutonium-239` triggers self-sustaining fission heat (`2,200–2,850°C`), while `Uranium-235`, `Plutonium-239`, and `Radium-226` emit controlled straight-line ionizing `Radiation Particle` (`α/β/γ`) rays and periodic fission sparks that heat targets and boil `Water`. Surrounding cores with `Lead Shield` (`Pb`) absorbs 100% of escaping radiation particles and sparks while damping fission heat.
   - **Violent Alkali Metals + Water / Vapor**: Touching `Water`, `Heavy Brine`, `Ice`, `Steam`, or acids causes `Solid Sodium`, `Solid Potassium`, `Sodium`, or `Lithium` to blast violently and chain-detonate adjacent sodium/potassium blocks with shockwaves, golden/lilac/crimson flames, and sparks (`Solid Sodium` melts only when heated dry). Ambient water vapor mist only triggers alkali blocks when **Alkali Vapor Trigger** is enabled in Settings / 3-Dot Menu.
   - **Acetylene Gas Flare (`Calcium Carbide` + Water)**: Dropping `Calcium Carbide` onto `Water`, `Heavy Brine`, or `Steam` immediately ignites hot golden acetylene flame jets and sparks.
   - **Pyrophoric White Phosphorus**: `White Phosphorus` (`P₄`) spontaneously auto-ignites in warm air above `34°C` with thick smoke, but stays safely inert submerged under `Water`.
   - **Hypergolic Ignition**: `Hydrazine` + (`Liquid Oxygen`, `Nitric Acid`, `Sulfuric Acid`, or `H₂O₂ Propellant`) ignites immediately on contact into supersonic `Rocket Exhaust`.
   - **Corrosive Liquids, Reactive Oxidising Acid Bath & Natural Minerals**: `Hydrochloric Acid`, `Sulfuric Acid`, `Nitric Acid`, `Citric Acid`, and `H₂O₂ Propellant` each exhibit distinct reactivity (`HCl` fastest on aluminum/steel; `Sulfuric Acid` chars organics & `Tree Sap` and heats with `Water`; `Nitric Acid` oxidises copper/basalt; `Citric Acid` gently etches metal while fizzing vigorously on `Chalk`). Mixing `Sulfuric Acid` or `Nitric Acid` with `H₂O₂ Propellant` creates a **Reactive Oxidising Acid Bath** (`175–215°C` exothermic effervescent foaming with accelerated charring of `Wood Plank`, `Paraffin Wax`, `Tree Sap`, `Honey`, `Soil`, and carbon dusts — boosted inside acid-safe `Lab Glass`, `Thermal Ceramic`, and `Solid Gold` vessels). Meanwhile, `Salt` dissolves into `Heavy Brine` and depresses `Ice` freezing down to `-12°C`, and `Clay` darkens when wet and kiln-bakes permanently into `Brick Wall` above `950°C`.
   - **H₂O₂ Decomposition**: `H₂O₂ Propellant` decomposes into hot `Steam` on `Steel Conductor` or heat (`≥ 140°C`).
   - **Wet Powder Safety & Superabsorbent Hydrogel**: Touching `Water` or `Heavy Brine` puts out open fire and keeps `Blast Powder`, `Flash Powder`, `Sparkler Dust`, `Crimson Flare Dust`, `White Fountain Dust`, and `Dragon Breath Dust` completely inert while wet. Meanwhile, `Polyacrylic` (SAP diaper/pad polymer) rapidly soaks up any non-molten liquid (`Water`, oils, solvents, acids, or custom fluids) and swells into cohesive half-solid `Polyacrylic Gel`.
   - **Flame Colorants (`Copper Salt` & `Strontium Salt`)**: `Copper Salt` tints nearby flames & fountains vivid emerald-cyan; `Strontium Salt` tints flames vivid ruby-crimson.
   - **Surface-Inward Powder Burning & Smoke**: Dry powders (`Charcoal Dust`, `Coal Dust`, `Wood Sawdust`, `Sulfur Powder`, metal dusts, and pyrotechnics) burn steadily inward only at exposed air/flame surfaces with localized ember glows and release wispy `Soot / Smoke`, rather than flashing or yellowing whole piles at once.
   - **Slow Top-Down Clean Oil Burning**: Hydrocarbon pools burn slowly, calmly, and strictly at air-exposed surfaces with clean flames (no oil gas or smoke buildup) unless mixed with an oxidiser.

---

## 4. Complete Material Catalog (126 Built-In Selectable Items + 25 Custom Blend Slots & 11 Automatic States)

### Category 1: Fuels & Oils (19)
- **Kerosene (RP-1)** (`C₁₂H₂₆`) — `Flameability 16/28` — `ρ 0.81` • `HYDROCARBON` • Refined rocket kerosene; mixes with oils, floats on water, burns slowly top-down with clean orange-gold flame.
- **Methanol** (`CH₃OH`) — `Flameability 18/25` — `ρ 0.79` • `AMPHIPHILIC` • Alcohol fuel; mixes with both water and oils, burns with a clean pale-blue flame.
- **Crude Oil** (`CₙH₂ₙ₊₂`) — `Flameability 11/28` — `ρ 0.89` • `HYDROCARBON` • Heavy petroleum; mixes into lighter oils and burns slowly from top surface down.
- **Petrol (Gasoline)** (`C₈H₁₈`) — `Flameability 21/20` — `ρ 0.74` • `HYDROCARBON` • Volatile light hydrocarbon; lights easily, swirls with oils, and burns steadily top-down.
- **Diesel** (`C₁₄H₃₀`) — `Flameability 12/30` — `ρ 0.85` • `HYDROCARBON` • Dense fuel oil; requires slight preheating to ignite, then burns slowly.
- **Hydrazine** (`N₂H₄`) — `Flameability 33/28` — `ρ 1.02` • `AQUEOUS` • Hypergolic spacecraft fuel; ignites spontaneously with `LOX`, `Nitric Acid`, or `H₂O₂`.
- **Liquid Methane** (`LCH₄`) — `Flameability 27/07` — `ρ 0.42` • `CRYOGEN` • Cryogenic (`-162°C`) Methalox rocket fuel; floats above all oils with a clean blue flame.
- **Ethanol** (`C₂H₅OH`) — `Flameability 17/25` — `ρ 0.79` • `AMPHIPHILIC` • Alcohol rocket propellant; mixes with water & oils, burns blue-amber.
- **Napalm Gel** (`Gel-HC`) — `Flameability 09/27` — `ρ 0.92` • `HYDROCARBON` • Viscous incendiary gel (`viscosity 7`); clings to surfaces and sustains slow hot fire (`1,280°C`).
- **Liquid Propane** (`C₃H₈`) — `Flameability 25/15` — `ρ 0.49` • `HYDROCARBON` • Pressurized cold alkane (`-42°C`); ultra-buoyant and burns in a vivid blue-gold jet.
- **Bunker Heavy Oil** (`Heavy C₂₀+`) — `Flameability 08/33` — `ρ 0.97` • `HYDROCARBON` • Thickest residual oil (`viscosity 8`); almost as dense as water and burns longest.
- **Jet-A1 Fuel** (`C₁₂H₂₃`) — `Flameability 16/28` — `ρ 0.80` • `HYDROCARBON` • Fluid aviation kerosene; mixes with all oils.
- **Biodiesel** (`FAME`) — `Flameability 11/36` — `ρ 0.88` • `HYDROCARBON` • High-flash-point ester oil; burns steadily and slowly.
- **Synthetic Motor Oil** (`SAE 5W-30`) — `Flameability 09/44` — `ρ 0.86` • `HYDROCARBON` • Viscous lubricating oil; needs high heat to ignite, then burns long.
- **Pine Turpentine** (`C₁₀H₁₆`) — `Flameability 19/27` — `ρ 0.86` • `HYDROCARBON` • Volatile terpene oil; ignites readily with luminous flames.
- **Avgas 100LL** (`C₈H₁₈+`) — `Flameability 21/20` — `ρ 0.72` • `HYDROCARBON` • Ultra-light high-octane fuel; floats above kerosene and burns blue-gold.
- **Acetone** (`C₃H₆O`) — `Flameability 27/23` — `ρ 0.78` • `AMPHIPHILIC` • Ultra-fluid amphiphilic solvent fuel; mixes with both water and oils, igniting crisply with cyan-blue flames.
- **Mineral Oil** (`C₁₈H₃₈`) — `Flameability 17/39` — `ρ 0.85` • `HYDROCARBON` • Refined dielectric hydrocarbon oil; calm non-volatile insulator fluid floating cleanly on `Water`.
- **Tree Sap** (`C₁₀H₁₆O`) — `Flameability 16/33` — `ρ 1.06` • `HYDROCARBON` • Sticky golden natural resin (`viscosity 7`); flows slowly, chars on `Sulfuric Acid` contact, and burns with warm amber flames.

### Category 2: Base & Metal Powders (18)
- **Silica Sand** (`SiO₂(p)`) — Non-flammable — `ρ 2.65` • Granular quartz; forms natural cones, sinks in water, fuses into `Lab Glass` at `1,450°C+`.
- **Wood Sawdust** (`Cellulose`) — `Flameability 21/40` — `ρ 0.45` • Combustible wood dust; floats on water and leaves `Wood Ash` + smoke.
- **Coal Dust** (`C(s)`) — `Flameability 10/44` — `ρ 1.35` • Dense carbon dust; sinks in water and sustains `1,380°C` ember combustion when dry.
- **Wood Ash** (`K₂CO₃`) — Non-flammable — `ρ 0.60` • Light ash residue; floats on water.
- **Aluminum Dust** (`Al(p)`) — `Flameability 42/71` — `ρ 2.70` • Glinting metallic powder; sparks at high heat and crafts into `Thermite`, `White Fountain Dust`, or `Sparkler Dust`.
- **Magnesium Grain** (`Mg(p)`) — `Flameability 35/59` — `ρ 1.74` • Bright-burning metal; emits a blinding white `2,650°C` glow and melts steel/basalt.
- **Sulfur Powder** (`S₈(p)`) — `Flameability 19/37` — `ρ 2.07` • Dry yellow crafting powder; burns with a blue-violet flame.
- **Charcoal Dust** (`C(bio)`) — `Flameability 13/43` — `ρ 0.55` • Lightweight carbon crafting dust; floats on water and glows as embers.
- **Copper Salt** (`CuCl₂`) — Non-flammable — `ρ 2.90` • Teal mineral colorant; tints nearby flames and `Sparkler Dust` fountains emerald-cyan.
- **Iron Filings** (`Fe(s)`) — `Flameability 24/53` — `ρ 4.20` • Dense metallic iron grains; showers branching golden sparkler trails in flame and crafts `Dragon Breath Dust`.
- **Titanium Powder** (`Ti`) — `Flameability 30/48` — `ρ 2.65` • Pyrotechnic titanium metal grains; emits dazzling white-silver spark plumes and crafts `White Fountain Dust`.
- **Strontium Salt** (`Sr(NO₃)₂`) — `Flameability 21/49` — `ρ 2.40` • Ruby-red flare oxidiser salt; tints flames vivid crimson and crafts `Crimson Flare Dust`.
- **Clay** (`Al₂Si₂O₅`) — Non-flammable — `ρ 2.15` • Cohesive natural mineral clay; holds steep damp banks against `Water` and kiln-bakes into solid `Brick Wall` above `950°C`.
- **Salt** (`NaCl`) — Non-flammable — `ρ 2.16` • Natural halite salt crystals; dissolves cleanly into `Water` forming `Heavy Brine` and melts adjacent `Ice` down to `-12°C`.
- **Chalk** (`CaCO₃`) — Non-flammable — `ρ 2.71` • Porous limestone calcium carbonate powder; fizzes vigorously with CO₂ bubbles on contact with any acid.
- **Soil** (`Humus`) — Non-flammable — `ρ 1.38` • Natural organic garden topsoil; soaks up nearby `Water` to form cohesive `Mud` and scorches into `Wood Ash` + smoke above `750°C`.
- **Mud** (`Soil(aq)`) — Non-flammable — `ρ 1.65` • Thick cohesive wet mud (`viscosity 9`); holds dense slumped piles, steams dry back into `Soil` above `108°C`, and bakes into `Brick Wall` above `950°C`.
- **Snow** (`H₂O(s)`) — Non-flammable — `ρ 0.45` • Fluffy `-6°C` natural snow crystals; drifts gently, cools hot surfaces, extinguishes flames, and melts into `Water` above `2°C` (or `-12°C` with `Salt` or `Heavy Brine`).

### Category 3: Oxidisers (5)
- **Hydrox (LH₂/LOX)** (`2H₂ + O₂`) — `Flameability 52/02` — `ρ 0.35` • `CRYOGEN` • Self-oxidising cryogenic propellant (`-190°C`); detonates into white-cyan `Rocket Exhaust`.
- **Liquid Oxygen** (`LOX (O₂)`) — Non-flammable (Oxidiser) — `ρ 1.14` • `CRYOGEN` • Cryogenic oxidiser (`-183°C`); sinks under oils & water and supercharges combustion.
- **Nitromethane** (`CH₃NO₂`) — `Flameability 23/27` — `ρ 1.14` • `HYDROCARBON` • Self-oxidising fuel; burns intensely (`1,850°C`) even inside sealed chambers.
- **Oxidiser Salt** (`OX-Salt`) — Non-flammable (Oxidiser) — `ρ 2.11` • Crystalline oxidiser powder; boosts adjacent powder burn rate and crafts reactive blends.
- **Iron Oxide Dust** (`Fe₂O₃`) — Non-flammable (Oxidiser) — `ρ 5.24` • Heavy rust-red oxide powder; pairs with `Aluminum Dust` or `Titanium Powder` to craft `Thermite Powder`.

### Category 3B: Corrosive Liquids (5)
- **H₂O₂ Propellant** (`90% H₂O₂`) — Non-flammable (Oxidiser) — `ρ 1.45` • `AQUEOUS` • High-test oxidising corrosive liquid; decomposes into hot `Steam` on `Steel` or heat (`140°C+`), ignites `Hydrazine`, and forms an exothermic effervescent charring bath with `Sulfuric Acid` or `Nitric Acid`.
- **Nitric Acid** (`HNO₃`) — Non-flammable (Oxidiser) — `ρ 1.51` • `AQUEOUS` • Fuming hypergolic oxidising acid; ignites `Hydrazine`, oxidises `Copper`/`Steel`/`Basalt`, forms a Reactive Oxidising Acid Bath with `H₂O₂ Propellant`, and fizzes `Chalk`.
- **Sulfuric Acid** (`H₂SO₄`) — Non-flammable (Oxidiser) — `ρ 1.84` • `AQUEOUS` • Heavy dehydrating acid; chars `Wood Plank`, `Paraffin Wax`, `Tree Sap` & `Honey`, forms an exothermic foaming bath with `H₂O₂ Propellant`, dissolves metals, and heats violently on `Water` dilution (`Solid Gold` immune).
- **Hydrochloric Acid** (`HCl`) — Non-flammable — `ρ 1.18` • `AQUEOUS` • Strong mineral acid; rapidly dissolves reactive metals (`Aluminum`, `Steel`, `Gallium`) with vigorous H₂ fizzing and effervesces briskly on `Chalk`, while sparing stone and organics.
- **Citric Acid** (`C₆H₈O₇`) — Non-flammable — `ρ 1.24` • `AQUEOUS` • Mild organic citrus acid; fizzes briskly with CO₂ bubbles on `Chalk` while gently etching reactive metals and leaving stone, glass, and organics untouched.

### Category 4: Coolants & Heavy Fluids (9)
- **Water** (`H₂O`) — Non-flammable — `ρ 1.00` • `AQUEOUS` • High heat capacity coolant; freezes at `0°C`, releases subtle ambient vapor, boils at `100°C`, extinguishes fire, wets powders inert.
- **Liquid Nitrogen** (`LN₂`) — Non-flammable — `ρ 0.81` • `CRYOGEN` • Extreme `-196°C` cryogen; flash-freezes water and cools lava.
- **Liquid Mercury** (`Hg`) — Non-flammable — `ρ 13.53` • `METAL` • Ultra-dense shimmering liquid metal; sinks beneath `Lava` and conducts heat rapidly (`88%`).
- **Glycerin** (`C₃H₈O₃`) — `Flameability 12/39` — `ρ 1.26` • `AQUEOUS` • Dense syrupy polyol (`viscosity 5`); sinks below water and burns only at very high heat (`160°C+` flash).
- **Superfluid Helium** (`He-II`) — Non-flammable — `ρ 0.125` • `CRYOGEN` • Zero-viscosity `-269°C` quantum cryogen (`98%` conductivity); quenches magma almost instantly.
- **Silicone Oil** (`PDMS`) — `Flameability 11/53` — `ρ 0.97` • `HYDROCARBON` • High-temperature thermal bath oil (`315°C` flash, `380°C` boil) for high-heat cooling baths.
- **Liquid Gallium** (`Ga(l)`) — Non-flammable — `ρ 6.09` • `METAL` • Mirror-silver liquid metal molten at hand warmth (`34°C`); freezes back into `Solid Gallium` below `28°C`.
- **Heavy Brine** (`NaCl(aq)`) — Non-flammable — `ρ 1.21` • `AQUEOUS` • Dense salt-saturated coolant; sinks beneath freshwater, resists freezing to `-21°C`, and triggers alkali water blasts.
- **Honey** (`C₆H₁₂O₆`) — Non-flammable — `ρ 1.42` • `AQUEOUS` • Thick golden amber nectar (`viscosity 9`); sinks slowly under `Water`, mixes gradually, and reacts with `Sulfuric Acid` or `210°C+` heat into foaming carbon.

### Category 5: Reactive & Craft Powders (10)
- **Blast Powder** (`Ox+C+S`) — `Flameability 93/40` — `ρ 1.70` • Fast-burning powder; emits a localized radial shockwave & sparks when dry (inert when wet).
- **Sparkler Dust** (`Ox+Al+Mg`) — `Flameability 24/40` — `ρ 2.05` • Fountain powder; sprays colorful ballistic sparks instead of blasting (inert when wet).
- **Thermite Powder** (`Al+Fe₂O₃`) — `Flameability 27/92` — `ρ 3.80` • Extreme `2,750°C` exothermic blend; requires `Magnesium` or `Igniter Torch` to start, melts `Steel`/`Basalt` and fuses `Sand`.
- **Flash Powder** (`Ox+Mg`) — `Flameability 99/39` — `ρ 1.95` • Fast magnesium-oxidiser blend; creates a bright white-gold flash & pulse (inert when wet).
- **Smoke Flare Dust** (`Ox+S+C+Si`) — `Flameability 16/39` — `ρ 1.65` • Moderated slow-burn pyrotechnic mix producing dense billowing smoke plumes.
- **Calcium Carbide** (`CaC₂`) — `Flameability 29/41` — `ρ 2.22` • Hydro-reactive carbide grains; erupts immediately into acetylene flame jets & sparks when touching `Water`, `Heavy Brine`, or `Steam`.
- **Crimson Flare Dust** (`Sr·Mg·OX`) — `Flameability 27/38` — `ρ 2.15` • Crafted ruby flare mix (`Strontium Salt` + `Magnesium` + `Oxidiser`); sustains intense crimson flame & spark jets.
- **White Fountain Dust** (`Ti·Al·OX`) — `Flameability 29/40` — `ρ 2.30` • Crafted silver-white fountain mix (`Titanium` + `Aluminum` + `Oxidiser`); fires dazzling white spark plumes upward.
- **Dragon Breath Dust** (`Fe·C·OX`) — `Flameability 26/39` — `ρ 2.45` • Crafted crackling gold-ember mix (`Iron Filings` + `Charcoal` + `Oxidiser`); showers cascading golden sparks & glowing embers.
- **Polyacrylic** (`(C₃H₃NaO₂)ₙ`) — `Flameability 14/48` — `ρ 0.75` • Superabsorbent polymer (SAP) used in diapers & pads; rapidly soaks up any non-molten liquid (`Water`, oils, fuels, solvents, acids) and swells into cohesive half-solid `Polyacrylic Gel`.

### Category 6: Custom Fuels (4 Default + Up to 25 Live Blends)
Default specs before customization (live `Flameability XX/YY` updates automatically when edited in **Custom Fuel Designer**):
- **Custom Blend A** (`Mix-A`) — `Flameability 17/27` — `ρ 0.78` • `HYDROCARBON`
- **Custom Blend B** (`Mix-B`) — `Flameability 15/28` — `ρ 0.85` • `AMPHIPHILIC`
- **Custom Blend C** (`Mix-C`) — `Flameability 14/29` — `ρ 0.94` • `HYDROCARBON`
- **Custom Blend D** (`Mix-D`) — `Flameability 21/26` — `ρ 1.08` • `AMPHIPHILIC` (Oxidiser)

### Category 7: Fire, Sparks & Thermal (6)
- **Lava** (`SiO₂(l)`) — Non-flammable — `ρ 2.80` • `1,150°C` molten rock; remains liquid for `10s+`, visibly darkens & thickens into magma (`< 810°C`), and solidifies into `Basalt Wall` below `650°C`.
- **Flame** (`Plasma`) — Non-flammable — `920°C` rising fire; boils water on contact and ignites flammable materials past their flash point.
- **Blue Plasma Flame** (`O₂-Flame`) — Non-flammable — `1,650°C` intense oxygen-rich blue flame element; rapidly melts `Tin Powder`, ignites `Thermite`, and boils water.
- **Emerald Chem Flame** (`Cu/B-Flame`) — Non-flammable — `1,350°C` copper-boron chemical flame element; burns vivid emerald-green.
- **Igniter Torch** (`1800°C`) — Non-flammable — Fixed `1,800°C` solid heater block for boilers, nozzles, and high-temp ignition.
- **Spark Ember** (`Spark`) — Non-flammable — Ballistic `1,450°C` glowing ember that arcs under gravity, bounces off walls, and lights metals & powders.

### Category 8: Walls & Solids (24)
- **Solid Concrete** (`CaSiO₃`) — Non-flammable — Color-customizable structural concrete wall (only Concrete supports color customization; defaults to gray). Melts above `1,650°C`.
- **Brick Wall** (`Al₂O₃·SiO₂`) — Non-flammable — Kiln-fired masonry terracotta brick wall with mortar pattern; melts into `Lava` above `1,520°C`.
- **Indestructible** (`Absolute`) — Non-flammable — Unbreakable armored barrier immune to blasts, `Nitric Acid`, `Sulfuric Acid`, thermite, lava, and all temperatures (use Eraser to remove).
- **Wood Plank** (`Timber`) — `Flameability 23/43` — Structural timber barrier that holds liquids dry until lit, then burns briskly like real wood into `Wood Ash`, `Charcoal Dust`, and smoke.
- **Exploder Block** (`HE-Core`) — `Flameability 76/34` — Programmable high-explosive solid block (defaults shown; editable **Explosiveness `1–10`** and **Lighting-Up Sensitivity `1–10`** update its live `Flameability XX/YY`).
- **Dynamite Bomb** (`TNT-Stick`) — Non-flammable — `ρ 1.65` • Movable, throwable dynamite stick that stays in your hand while dragging. Tap to light its fuse, flick to throw, or drop it hard to detonate. Build custom bombs packed with any existing powders and items via the **Custom Dynamite** builder.
- **Thermal Ceramic** (`ZrO₂-Tile`) — Non-flammable — Translucent aerospace `1%` conductivity thermal insulator tile; resists acids, shows internal chamber reactions clearly, and withstands up to `2,500°C`.
- **Copper Pipe Wall** (`Cu(s)`) — Non-flammable — `98%` conductivity copper exchanger wall; conducts heat faster than steel, tints flames emerald-green, and melts at `1,085°C`.
- **Obsidian** (`Volcanic`) — Non-flammable — Blast-resistant dark volcanic mineral wall; holds molten `Lava` safely up to `1,650°C`.
- **Basalt Wall** (`SiO₂(s)`) — Non-flammable — Stone tank/nozzle wall; melts into `Lava` above `1,280°C`.
- **Steel Conductor** (`Fe-C`) — Non-flammable — `92%` conductivity alloy wall; transfers heat rapidly across walls and decomposes `H₂O₂`.
- **Lab Glass** (`Borosilicate`) — Non-flammable — Translucent `5%` conductivity insulated glass with crisp specular rims; resists `Nitric Acid`, `Sulfuric Acid`, and `H₂O₂` acid baths while keeping fluids visible inside.
- **Ice** (`H₂O(s)`) — Non-flammable — Frozen `-15°C` barrier; melts into `Water` above `1°C`.
- **Lead Shield** (`Pb`) — Non-flammable — `ρ 11.34` • Heavy radiation shielding metal wall; blocks 100% of `Radiation Particle` rays & radioactive sparks and damps fission heat.
- **Solid Aluminum** (`Al(s)`) — Non-flammable — `ρ 2.70` • Lightweight structural metal solid (`88%` thermal conductivity); melts cleanly at `660°C` into `Molten Metal` and cools back to `Solid Aluminum`.
- **Solid Sodium** (`Na(s)`) — `Flameability 18/35` — `ρ 0.97` • Solid reactive alkali metal block; blasts violently with shockwaves & sparks on `Water`, ambient water vapor, `Ice`, or acid contact; melts at `98°C` when dry.
- **Solid Potassium** (`K(s)`) — `Flameability 21/32` — `ρ 0.86` • Ultra-reactive silvery-lilac solid alkali metal; erupts violently with lilac-violet flames on `Water`, vapor, or acid contact; melts at `63°C`.
- **Solid Coal** (`C(s)`) — `Flameability 14/47` — `ρ 1.45` • Dense anthracite coal seam block; sustains glowing ember combustion with smoke and crumbles into `Coal Dust` & `Wood Ash`.
- **Solid Titanium** (`Ti(s)`) — Non-flammable — `ρ 4.51` • High-strength aerospace metal wall; acid-resistant structural barrier melting at `1,668°C`.
- **Solid Gold** (`Au(s)`) — Non-flammable — `ρ 19.32` • Noble heavy metal conductor wall (`94%` conductivity); 100% immune to `Sulfuric Acid` & `Nitric Acid`, melts at `1,064°C`.
- **Dry Ice** (`CO₂(s)`) — Non-flammable — `ρ 1.56` • Cryogenic `-78°C` solid carbon dioxide block; sublimates above `-62°C` directly into cold `Cryo Vapor`.
- **Paraffin Wax** (`C₂₅H₅₂`) — `Flameability 18/42` — `ρ 0.90` • Waxy solid candle block; melts cleanly above `58°C` into liquid `Mineral Oil` or burns steadily with tall golden flames.
- **Rubber Block** (`C₅H₈(s)`) — `Flameability 20/45` — `ρ 1.15` • Elastic thermal & acid insulator block; burns slowly with orange flames & thick dark smoke past `285°C`.
- **Solid Gallium** (`Ga(s)`) — Non-flammable — `ρ 5.91` • Silvery low-melting metal block; melts at `30°C` into `Liquid Gallium` and freezes solid again below `28°C`.

### Category 9: Chemical & Radioactive Elements (7)
- **Uranium-235** (`²³⁵U`) — Non-flammable — `ρ 19.10` • Ultra-dense radioactive fissile metal; clusters self-heat up to `2,200°C`, boil water, and emit controlled ionizing `Radiation Particle` rays & sparks (shielded by `Lead Shield`).
- **Plutonium-239** (`²³⁹Pu`) — Non-flammable — `ρ 19.86` • Supercritical actinide; surges with Cherenkov cyan fission heat (`2,850°C`) and ionizing `Radiation Particle` rays & sparks (shielded by `Lead Shield`).
- **Radium-226** (`²²⁶Ra`) — Non-flammable — `ρ 5.50` • Radioluminescent element; glows neon green and emits steady decay warmth, green radiation sparks, and `Radiation Particle` rays.
- **Tin Powder** (`Sn`) — Non-flammable — `ρ 7.31` • Silvery low-melting metal powder; melts cleanly into liquid `Molten Tin` at `232°C` and freezes solid again below `228°C`.
- **Sodium** (`Na`) — `Flameability 29/35` — `ρ 0.97` • Reactive alkali metal powder; barely floats on `Water` and blasts explosively with golden sparks on Water, vapor, or acid contact.
- **Lithium** (`Li`) — `Flameability 24/40` — `ρ 0.53` • Lightest solid metal; floats high on oils & `Water`, fizzing crimson-magenta flames upon touching Water.
- **White Phosphorus** (`P₄`) — `Flameability 22/27` — `ρ 1.82` • Pyrophoric waxy element; auto-ignites spontaneously above `34°C` with thick smoke unless stored under `Water`.

### Category 10: Machines & Electricity (19)
- **Mixer Bucket** (`Mix-2px`) — Non-flammable — `ρ 7.80` • Drag on canvas to aim the sky-blue outline and release to stamp a bucket-shaped blending chamber (`Mixer Housing` walls + spinning `Mixer Impeller` blades) that churns & crafts trapped powders and fluids and jets them out its bottom `2px` discharge hole at high speed.
- **Mixer Impeller** (`Agitate`) — Non-flammable — `ρ 7.90` • Motorized turbine blade that swirls & blends adjacent powders and liquids and accelerates downward flow; spins extra fast when wired to a `Power Cell` or `Solar Generator`.
- **Copper Wire** (`Cu-Wire`) — Non-flammable — `ρ 8.96` • `96%` conductivity electrical conductor carrying power losslessly in 8 directions from `Power Cell`, `Battery + Pole`/`Battery − Pole`, or `Solar Generator` blocks through closed `Power Switch` relays to machines and conductive metals; Joule-heats with Kelvin glow and melts above `1,085°C`.
- **Power Cell** (`12V-Li`) — Non-flammable — `ρ 2.45` • Constant 15V DC power source energizing connected `Copper Wire`, closed `Power Switch` gates, conductive metals, and electric machines.
- **Power Switch** (`ON/OFF`) — Non-flammable — `ρ 4.20` • Interactive circuit toggle relay (defaults ON). Tap an existing switch block on canvas with Pen to flip it ON/OFF without painting over it.
- **Tesla Arc Coil** (`HV-Arc`) — Non-flammable — `ρ 7.80` • High-voltage discharge coil that fires electric `Spark Ember` bolts across `2–6` cell air gaps whenever powered.
- **Electric Heater** (`NiCr-Ω`) — Non-flammable — `ρ 8.40` • Resistive Nichrome heater block that glows cherry-orange and ramps toward `1,350°C` while electrically powered.
- **Peltier Cooler** (`TEC-Cryo`) — Non-flammable — `ρ 6.20` • Thermoelectric cooling plate chilling adjacent matter toward `-185°C` while electrically powered to freeze `Water` and condense `Steam`.
- **Turbo Pump** (`Jet-Imp`) — Non-flammable — `ρ 7.60` • High-pressure downward nozzle accelerating powders, fluids, and gases vertically downward (`2.45` idle, boosted to `3.55` when powered).
- **Rotary Crusher** (`WC-Mill`) — Non-flammable — `ρ 8.90` • Carbide rotary mill pulverizing adjacent brittle solids (`Brick Wall`, `Solid Concrete`, `Basalt Wall`, `Lab Glass` → `Silica Sand`; `Wood Plank` → `Wood Sawdust`; `Solid Coal` → `Coal Dust`; `Ice` → `Snow`; `Solid Aluminum`/`Solid Titanium` → metal dusts) with `3.6x` speed and sparks when powered.
- **Conveyor Belt →** (`Conv-R`) — Non-flammable — `ρ 6.80` • Rightward motorized roller belt transporting settled powders and liquids smoothly `+X` (boosted to turbo speed when powered).
- **← Conveyor Belt** (`Conv-L`) — Non-flammable — `ρ 6.80` • Leftward motorized roller belt transporting settled powders and liquids smoothly `-X` (boosted to turbo speed when powered).
- **Updraft Blower** (`Fan-Up`) — Non-flammable — `ρ 5.60` • High-lift upward impeller fan pulling powders, liquids, flames, and gases straight upward `-Y` (`3.5` lift when powered).
- **Centrifuge** (`Split-ρ`) — Non-flammable — `ρ 8.10` • High-G hydrocyclone density separator that actively sorts nearby mixed liquids and powders by density (heavy down, light up); radius & force triple when powered.
- **Solar Generator** (`PV-Cell`) — Non-flammable — `ρ 2.90` • Photovoltaic panel outputting clean `12V` electricity whenever exposed to unobstructed overhead light (including through `Lab Glass`) or bright nearby `Flame`/`Spark Ember`/`Lava` glow; cuts power automatically when shaded.
- **Battery + Pole** (`+V`) — Non-flammable — `ρ 2.60` • Positive (`+`) red battery terminal with customizable Voltage (`1.5–240V`), Amps (`0.5–100A`), and polarity flip in **Battery Config**. Connect to `Battery − Pole` via wires, metals, lead, iron dust, or salt water: short loops heat and melt the wire; long loops overheat the battery until it blasts.
- **Battery − Pole** (`−V`) — Non-flammable — `ρ 2.60` • Negative (`−`) blue battery ground terminal paired with `Battery + Pole` to drive real polarized circuits that Joule-heat metals, conductive powders, lead, and salt water into realistic Kelvin blackbody glow.
- **Robotic T-Rex** (`BioMech`) — Non-flammable — `ρ 3.20` • Autonomous articulated robotic T-Rex creature that patrols with heavy footsteps, hunts and eats `Chicken` entities, recoils from nearby explosions, sizzles and dissolves under acid drops, and burns under fire.
- **Chicken** (`Gallus`) — Non-flammable — `ρ 1.15` • Lively autonomous chicken that pecks, flaps, and scurries away from `Robotic T-Rex` predators and nearby blasts; vulnerable to acids, explosions, and fire.

### Automatic & Tool-Placed Simulation States (11 Non-Palette States)
- **Vacuum / Air** (`N₂/O₂`): Empty chamber air supplying surface oxygen.
- **Steam** (`H₂O(g)`): Rising water vapor (including gentle ambient surface mist) that condenses back into falling `Water` below `96°C`.
- **Molten Metal** (`M(l)`): Liquid molten metal (`Steel`, `Copper`, `Lead`, `Solid Gold`, `Solid Titanium`, `Uranium`, `Plutonium`, `Radium`, `Solid Aluminum`, `Aluminum Dust`, `Magnesium Grain`, `Solid Sodium`, `Solid Potassium`, `Sodium`, `Lithium`) preserving its exact source metal and cooling straight back into that original metal.
- **Molten Tin** (`Sn(l)`): Liquid molten silver-pewter metal formed when `Tin Powder` is heated above `232°C`; solidifies back below `228°C`.
- **Soot / Smoke** (`C(s)+CO₂`): Rising exhaust from pyrotechnics, combustible powder dusts, smoke flares, wood, coal, and phosphorus that vents cleanly past open borders.
- **Rocket Exhaust** (`Plasma Jet`): `2,200°C` propulsion plume from `Hydrox`, `Hydrazine`, and `LOX`.
- **Cryo Vapor** (`Cold Gas`): Chilled mist drifting from `Dry Ice`, `LN₂`, `LOX`, and `Superfluid Helium`.
- **Fluid/Powder Tap** (`Tap`): Yellow valve block placed by the **Tap** tool that continuously emits its assigned fluid or powder.
- **Radiation Particle** (`α/β/γ`): High-energy straight-line ionizing particle emitted by `Uranium-235`, `Plutonium-239`, and `Radium-226`; heats matter on contact and is 100% absorbed by `Lead Shield`.
- **Polyacrylic Gel** (`SAP·Gel`): Swollen half-solid hydrogel formed automatically when `Polyacrylic` soaks `Water`, oils, or other liquids; holds a cohesive semi-solid barrier tinted by the soaked liquid.
- **Mixer Housing** (`Alloy-M`): Conductive alloy bucket frame automatically stamped by `Mixer Bucket` with a precision `2px` bottom discharge chute.

---

## 5. Powder Crafting Combos (Auto Powder Mix & Natural Blending)

When base powders settle together dry (with **Blend & Craft** active or poured together naturally), they combine into reactive blends across all 11 built-in Auto-Mix recipes:

1. **Blast Powder** (`Flameability 93/40`): **75%** `Oxidiser Salt` + **15%** `Charcoal Dust` + **10%** `Sulfur Powder`
2. **Sparkler Dust** (`Flameability 24/40`): **50%** `Oxidiser Salt` + **25%** `Aluminum Dust` + **15%** `Magnesium Grain` + **10%** `Copper Salt`
3. **Thermite Powder** (`Flameability 27/92`): **75%** `Iron Oxide Dust` + **25%** `Aluminum Dust`
4. **Flash Powder** (`Flameability 99/39`): **60%** `Oxidiser Salt` + **40%** `Magnesium Grain`
5. **Smoke Flare Dust** (`Flameability 16/39`): **45%** `Oxidiser Salt` + **25%** `Sulfur Powder` + **20%** `Charcoal Dust` + **10%** `Silica Sand`
6. **Crimson Flare Dust** (`Flameability 27/38`): **45%** `Strontium Salt` + **30%** `Magnesium Grain` + **25%** `Oxidiser Salt`
7. **White Fountain Dust** (`Flameability 29/40`): **40%** `Titanium Powder` + **30%** `Aluminum Dust` + **30%** `Oxidiser Salt`
8. **Dragon Breath Dust** (`Flameability 26/39`): **45%** `Iron Filings` + **30%** `Charcoal Dust` + **25%** `Oxidiser Salt`
9. **Titanium Slag Thermite**: **55%** `Iron Oxide Dust` + **25%** `Aluminum Dust` + **20%** `Titanium Powder`
10. **Carbide Flash Mix**: **50%** `Calcium Carbide` + **25%** `Strontium Salt` + **25%** `Charcoal Dust`
11. **Emerald Copper Star**: **35%** `Copper Salt` + **25%** `Aluminum Dust` + **20%** `Magnesium Grain` + **20%** `Oxidiser Salt`

---

## 6. Example Build Blueprints (How to Make Things)

- **Steam Boiler Engine**: Build a `Basalt Wall` bottom chamber containing `Igniter Torch` + `Lava`. Place a horizontal `Steel Conductor` floor above it (acting as a heat exchanger), then fill the upper tank with `Water`. Watch water boil to `Steam`, rise, cool at the top, and rain back down in a closed cycle!
- **Bipropellant Rocket Nozzle**: Draw a `Basalt Wall` converging-diverging nozzle (`V` throat widening at the bottom). Put `Kerosene (RP-1)` and `Liquid Oxygen` in twin upper tanks separated by a thin `Steel Conductor` divider, place two `Igniter Torch` cells near the throat, and watch `Rocket Exhaust` shoot downward.
- **Sand-to-Glass Kiln**: Fill a `Basalt Wall` crucible with `Silica Sand`, layer `Thermite Powder` + a pinch of `Magnesium Grain` on top, and ignite with `Igniter Torch` or `Spark Ember`. Once heat passes `1,450°C`, the sand fuses permanently into solid `Lab Glass`.
- **Emerald & Crimson Fountains**: Pour `Sparkler Dust` or `White Fountain Dust` into a wide shallow `Basalt Wall` tray, dust a rim of `Copper Salt` or `Strontium Salt` on top, and touch one corner with `Flame` for vivid emerald or ruby spark plumes.
- **Nuclear Steam Reactor**: Build a `Lead Shield` outer shell with a `Steel Conductor` inner heat-exchanger tank filled with `Water`. Drop a cluster of `Uranium-235` or `Plutonium-239` in the core chamber—watch critical fission boil the upper tank to `Steam` while `Lead Shield` keeps stray radiation contained!
- **9-Layer Density Tower**: Build a tall `Lab Glass` column and pour `Liquid Mercury`, `Liquid Gallium`, `Sulfuric Acid`, `Glycerin`, `Heavy Brine`, `Water`, `Crude Oil`, `Kerosene`, `Petrol`, `Liquid Propane`, and `Charcoal Dust` (or use **Auto-Pour Fluids** in Sequential Drop mode) to watch every layer sort cleanly by density.

---

## 7. Fluides Script Code Editor Syntax & Reference

Open **3-Dot Menu → Fluides Script (Code Editor)** to author, save, and run declarative scripts. Your current script draft and saved scripts persist automatically across sheet closes and app restarts until manually reset or deleted.

### Block Structure & Comments
Every script consists of one or more blocks opened by `@typ.<Type>.` and closed by `@.fluides`. Inline comments start with `//`:
- **Supported `@typ.` Block Types**:
  - `@typ.Powder.` — Creates and saves a custom powder mix (and optionally auto-pours grains into the chamber).
  - `@typ.FluidMix.` (aliases `@typ.AutoPour.`, `@typ.LiquidMix.`) — Queues multi-liquid **Auto-Pour (mL)** batches.
  - `@typ.Fluid.` (aliases `@typ.Liquid.`, `@typ.Fuel.`, `@typ.CustomFluid.`) — Creates or updates a live custom fluid slot with full thermodynamic controls and optionally pours it.
  - `@typ.Tap.` — Places a yellow emitter tap for any fluid or powder at `@pos:(x,y)`.
  - `@typ.Solid.` (aliases `@typ.Block.`, `@typ.Wall.`, `@typ.Scene.`) — Paints solids/walls/exploders and applies Concrete color or Exploder tuning.

### Units & Ingredient Recipes (`@maker{...}`)
- `@maker{item_key(qty), item_key2(qty)}%` (or omit unit — `%` is always the default when no unit is written!) — Percentage ratios scaled cleanly to `@amount`.
- `@maker{item_key(qty), item_key2(qty)}l` — Explicit **liters (`1L = 1,000 mL`)** per liquid in `@typ.FluidMix.` (e.g. `@maker{sulfuric_acid(20), h2o2(25)}l`).
- `@maker{item_key(qty), item_key2(qty)}ml` — Explicit milliliter volumes for `@typ.FluidMix.` batches.
- `@maker{item_key(qty), item_key2(qty)}g` — Exact grain/gram quantities (`g` unit dispenses exact particle counts).
- **Live Material Key Autocomplete**: Use the **Material Keys** chip strip under the editor (filtered to your active `@typ.<Type>.`) to confirm and insert exact script keys like `h2o2`, `sulfuric_acid`, `nitric_acid`, `hydrochloric_acid`, `citric_acid`, `aluminium_dust`, `magnesium_grain`, `charcoal_dust`, `smoke_flare`, `blast_powder`, `flash_powder`, `oxidiser_salt`, `titanium_powder`, `tree_sap`, `glass`, `ceramic`, `solid_gold`, `solid_sodium`.

### Supported Directives (`@key:value`)
- **Identity & Visuals**: `@name:(Label)`, `@formula:(F)`, `@color:#RRGGBB`, `@accent:#RRGGBB`, `@base:<material_key>`
- **Combustion & Thermodynamics (`@typ.Fluid.` / `@typ.Powder.`)**: `@flameability:XX/YY`, `@flammable:true|false`, `@density:0.82`, `@viscosity:1..10`, `@boil:180`, `@freeze:-40`, `@flash:20`, `@ignite:210`, `@burn_temp:1750` (`500..3200°C`), `@temp:22`, `@heat_cap:2.1`, `@cond:0.25`
- **Chemistry & Flame Style**: `@flame_color:amber|blue|magenta|cyan|crimson|blue_gold|yellow|white|emerald` (or `0..8`), `@miscibility:hydrocarbon|aqueous|amphiphilic|metal|none`, `@oxidiser:true|false`, `@smoke:true|false`, `@propellant:true|false`
- **Execution, Placement & Block Config**: `@mode:craft|raw|pocketed|blended|sequential`, `@craft:true|false`, `@save:true|false`, `@spawn:true|false`, `@amount:45L` (supports `L`, `ml`, `g`, or plain number up to `120,000`), `@pos:(x,y)` (`x: 0..161`, `y: 0..263`), `@radius:4`, `@power:1..10` (Exploder), `@sensitivity:1..10` (Exploder)

### Runnable Script Examples
```text
@typ.Powder.
@name:(Test Pwdr)
@color:#EAB308
@maker{aluminium_dust(45), magnesium_grain(5), sand(50)}% // % or g for percentage and grams unit
@.fluides
```

```text
@typ.Fluid.
@name:(Hyper Blue Jet)
@formula:(HBJ-9)
@base:kerosene
@color:#06B6D4
@flameability:18/22
@flame_color:cyan
@spawn:true
@amount:6000
@.fluides
```
"""
    }
}

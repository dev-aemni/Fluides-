package com.example.simulation

object HelpContextProvider {

    const val FULL_HELP_CONTEXT: String = """# Fluides — 2D Thermodynamic Fluid, Powder & Reaction Sandbox

> **How Fluides Works & Color Key:** Fluides is a 2D falling-sand, thermodynamic liquid, reactive powder, and chemical element sandbox. Draw, pour, heat, freeze, sort liquids by density, craft dry powders, and trigger chemical or nuclear reactions — **every material name in this Help menu is colored in its exact in-game simulation color.**

---

## 1. Quick Overview & Controls

### Main Menu (Welcome Home)
- **Start**: Launches straight into your active chamber (`Blank Page` by default on launch).
- **Saved Projects**: Browse all saved blueprints (shows live thumbnail preview, particle count, ambient temperature, gravity, and last saved time). Tap any card to load a clean copy of its saved blueprint state.
- **New Project**: Create a fresh blueprint from 6 starter templates (`Blank Chamber`, `Rocket Engine Nozzle`, `Hydrocarbon Density Tower`, `Magma vs. Cryo Boiler`, `Hypergolic Propellant Lab`, `Powder & Spark Lab`) with custom ambient temperature (`-150°C` to `200°C`) and gravity (`Earth 1G`, `Lunar 0.35G`, `Zero-G`, `Inverted -1G`).
- **Import / Export `.fluds`**: Share or back up any project as a portable `.fluds` file using the system file picker (no extra permissions needed).
- **Help**: Opens this complete in-game reference manual.
- **Copy Help Context**: Copies this complete reference manual to your clipboard.

### Sandbox Canvas & Bottom Dock Controls
- **Pen**: Tap or drag on the `162 × 264` grid (`324 × 528` crisp 2x render) to draw walls or pour fluids, powders, and elements directly—liquids, powders, and walls replace gases, liquids, and powders underneath without cutting through existing solid walls, while flames go inside any material to heat, melt, ignite, or boil it.
- **Eraser**: Remove materials cell-by-cell.
- **Probe**: Tap any cell to inspect its exact material, live temperature (`°C`), `Flameability XX/YY` (if flammable), and burning status.
- **Tap (Yellow Tap Icon)**: Pick any fluid or powder and draw a yellow Tap valve that continuously releases that fluid or powder from itself until erased.
- **Brush Size (`1/50` to `50/50`)**: Discrete 50-step slider scaling from `250 mL` (single drop) up to `50.0L` (wide pour), shown as level + volume (e.g. `30/50`).
- **Quick Category Filter**: Dropdown next to the quick strip filters materials by `All Lists`, `Elements & Nuclear`, `Base Powders`, `Craft Powders`, `Fuels & Oils`, `Oxidisers`, `Coolants`, `Fire & Sparks`, `Solids`, or `Custom Fuels`.
- **All (Material Palette)**: Opens the full 75-item sheet with category filter chips, `Flameability XX/YY` badges, concrete color / exploder sliders, and Info buttons. Tapping an item keeps the menu open so you can browse freely—swipe down to close.
- **Quick Shortcuts Row (`Water`, `Wall`, `Flame`, `Mix`)**: Instant 1-tap shortcuts to `Water`, `Brick Wall`, `Flame`, and `Auto Powder Mix`, plus contextual **Color** / **Tune** buttons when `Solid Concrete` or `Exploder Block` is active.
- **Info & Clear**: Inspect the selected material's full thermodynamic profile, or wipe the live chamber cleanly.

### Top Bar & 3-Dot Lab Menu
- **Save & Save As (`Save` icon)**: Blueprints **never** overwrite automatically while you play, mix, or exit. Tap **Save** to overwrite the open blueprint with your current canvas, or tap **Save As...** to enter a new name and save it as a separate blueprint without modifying the original.
- **Play / Pause & Speed**: Tap the speed chip (`1x` / `2x`) or long-press for `0.5x`, `1x`, `2x`, `3x`, `4x`. When paused, **Step 1 Frame** advances a single physics tick.
- **Auto-Pour Fluids (mL)**: Dispense exact mL/L volumes of multiple liquids in **Pre-Blended** or **Sequential Drop** mode.
- **Auto Powder Mix (Recipes & Custom Mixes)**: Select any built-in recipe or tap **+ Custom Mix** to pick any dry powders, adjust exact **per-powder grain quantities**, scale batch totals (`20–1,200` grains), toggle **Blend & Craft** vs **Raw Ratio Grains**, and save or delete your own powder mixes.
- **Custom Fluid Designer**: Customize Slots `A–D` or tap **+ New Fluid** to create unlimited live custom fluids (up to 51 simultaneous blends), pick a **Base Oil / Fluid** preset, tune exact **`Flameability XX/YY`** (`01–99`) sliders/steppers, density, viscosity, boiling/freezing/auto-ignition/peak/spawn temperatures, heat capacity, thermal conductivity, flame color (`0–8`), miscibility, smoke, oxidiser, and propellant properties.
- **IR Thermal Vision**: Switches rendering to a live temperature heatmap (`-269°C` deep violet/blue up to `2,750°C+` white-hot).
- **Phone Tilt Gravity**: Uses smoothed accelerometer vectors to rotate full 2D gravity toward any angle as you tilt your phone—liquids pour, powders slide, and hot gases/vapors rise strictly opposite the active gravity vector.
- **Pages Manager / Rename & Edit / Main Menu**: Switch blueprints, edit ambient temperature/gravity, export `.fluds`, or return to the Main Menu without overwriting saved blueprints.

---

## 2. Understanding `Flameability XX/YY`

Every flammable fuel and reactive powder displays a four-digit **`Flameability XX/YY`** badge (`01`–`99` for both halves):

- **`XX` (Burn Speed, `01`–`99`)**: How fast the fuel consumes itself once lit.
  - `08–14`: Very slow heavy oils and dense carbons (*Bunker Heavy Oil `08/33`*, *Coal Dust `10/44`*, *Diesel `12/30`*) — great for long-lasting burners.
  - `16–25`: Moderate to brisk fuels (*Kerosene `16/28`*, *Methanol `18/25`*, *Petrol `21/20`*, *Sparkler Dust `24/40`*).
  - `33–52`: Rapid high-energy propellants & metal dusts (*Hydrazine `33/28`*, *Magnesium Grain `35/59`*, *Aluminum Dust `42/71`*, *Hydrox `52/02`*).
  - `93–99`: Ultra-fast reactive bursts (*Blast Powder `93/40`*, *Flash Powder `99/39`*).
- **`YY` (Ignition Heat Needed, `01`–`99`)**: How much flame or heat is needed to start burning.
  - `02–20`: Ignites almost instantly from a tiny spark or brief flame (*Hydrox `52/02`*, *Liquid Methane `27/07`*, *Liquid Propane `25/15`*, *Petrol `21/20`*).
  - `25–44`: Needs normal open flame contact (*Methanol `18/25`*, *Kerosene `16/28`*, *Blast Powder `93/40`*, *Charcoal Dust `13/43`*).
  - `59–92`: Requires intense sustained flame, sparks, or `Igniter Torch` (*Magnesium Grain `35/59`*, *Aluminum Dust `42/71`*, *Thermite Powder `27/92`*).

---

## 3. Core Physics & Reaction Rules

1. **Cohesive Drops & Axis-Separated Collisions**: Falling liquids and powders accumulate sub-pixel velocity and slide smoothly past angled corners without snagging or breaking apart in mid-air.
2. **Calm Hydrostatic Pools**: Settled liquids scan bidirectionally across basins to level completely flat without jittering.
3. **Density Sorting & Two-Way Buoyancy**:
   - Denser liquids sink underneath lighter liquids (e.g., *Liquid Mercury `13.53`* → *Nitric Acid `1.51`* → *Water `1.00`* → *Crude Oil `0.89`* → *Kerosene `0.81`* → *Petrol `0.74`* → *Liquid Propane `0.49`* → *Hydrox `0.35`* → *Superfluid Helium `0.125`*).
   - Lightweight powders (*Wood Sawdust `0.45`*, *Charcoal Dust `0.55`*, *Wood Ash `0.60`*) float upward through denser liquids like *Water*.
4. **Miscibility Groups (Mixing vs. Layering)**:
   - `HYDROCARBON` oils swirl and eddy-mix together cleanly.
   - `AQUEOUS` liquids blend together slowly.
   - `AMPHIPHILIC` fuels (*Methanol*, *Ethanol*, and certain Custom Blends) mix with **both** hydrocarbons and water.
   - Immiscible liquids separate cleanly by density.
5. **Phase Changes, Parent-Preserving Melting & Extreme Heat**:
   - `Water` freezes to `Ice` (`≤ 0°C`) and boils to `Steam` (`≥ 100°C`); `Steam` cools back into falling `Water` (`≤ 96°C`).
   - `Liquid Nitrogen`, `Liquid Oxygen`, and `Superfluid Helium` emit chilling `Cryo Vapor` mist when warmed.
   - Buoyant gases (`Steam`, `Soot / Smoke`, `Cryo Vapor`, `Flame`) swirl naturally opposite the active 2D tilt-gravity vector and vent cleanly across open chamber borders instead of clumping on ceilings.
   - **Parent-Preserving Melting & Solidification**: Every metal and solid melts into its matching liquid (`Molten Metal`, `Molten Tin`, or `Lava`) preserving its exact source identity and solidifies back into that **exact same material** upon cooling — `Tin Powder` (`232°C`/`228°C`), `Solid Potassium` (`63°C`/`58°C`), `Solid Sodium` (`98°C`/`92°C`), `Sodium` (`98°C`/`92°C`), `Lithium` (`180°C`/`172°C`), `Lead Shield` (`328°C`/`320°C`), `Plutonium-239` (`640°C`/`628°C`), `Magnesium Grain` (`650°C`/`638°C`), `Aluminum Dust` (`660°C`/`648°C`), `Solid Aluminum` (`660°C`/`648°C`), `Radium-226` (`700°C`/`688°C`), `Copper Pipe Wall` (`1,085°C`/`1,065°C`), `Uranium-235` (`1,132°C`/`1,115°C`), `Steel Conductor` (`1,370°C`/`1,345°C`), `Brick Wall` (`1,520°C`/`900°C`), `Solid Concrete` (`1,650°C`/`950°C`), `Obsidian` (`1,650°C`/`950°C`), `Lab Glass` (`1,850°C`/`1,100°C`), `Thermal Ceramic` (`2,500°C`/`1,450°C`), and `Basalt Wall` (`1,280°C`/`650°C`). Melted radioactive metals keep generating fission heat, sparks, and ionizing radiation while molten.
   - `Silica Sand` fuses into `Lab Glass` under extreme heat (`≥ 1,450°C`).
   - `Thermite Powder` and `Magnesium Grain` melt adjacent `Steel Conductor`, `Copper Pipe Wall`, `Lead Shield`, `Brick Wall`, `Solid Concrete`, and `Basalt Wall` into their exact molten liquid above `1,220°C`.
6. **Chemical, Nuclear & Pyrotechnic Rules**:
   - **Nuclear Fission, Radiation Particles & Lead Shielding**: Clustering `Uranium-235` (`2+` neighbors) or `Plutonium-239` triggers self-sustaining fission heat (`2,200–2,850°C`), while `Uranium-235`, `Plutonium-239`, and `Radium-226` continuously emit straight-line ionizing `Radiation Particle` (`α/β/γ`) rays and periodic fission sparks that heat targets and boil `Water`. Surrounding cores with `Lead Shield` (`Pb`) absorbs 100% of escaping radiation particles and sparks while damping fission heat.
   - **Alkali Metals + Water**: Dropping `Solid Sodium`, `Solid Potassium`, `Sodium`, or `Lithium` onto `Water`, `Ice`, `Steam`, or acids triggers violent exothermic reactions (both solid and molten)—`Solid Sodium` / `Sodium` pop with shockwaves & golden sparks, `Solid Potassium` erupts with lilac-violet flames & sparks, and `Lithium` fizzes crimson-magenta flames.
   - **Pyrophoric White Phosphorus**: `White Phosphorus` (`P₄`) spontaneously auto-ignites in warm air above `34°C` with thick smoke, but stays safely inert submerged under `Water`.
   - **Hypergolic Ignition**: `Hydrazine` + (`Liquid Oxygen`, `Nitric Acid`, or `H₂O₂ Propellant`) ignites immediately on contact into supersonic `Rocket Exhaust`.
   - **Nitric Acid Corrosion**: `Nitric Acid` slowly corrodes `Basalt Wall` and `Steel Conductor` into smoke (use `Lab Glass` or `Lead Shield` for acid tanks).
   - **H₂O₂ Decomposition**: `H₂O₂ Propellant` decomposes into hot `Steam` on `Steel Conductor` or heat (`≥ 140°C`).
   - **Wet Powder Safety**: Touching `Water` puts out open fire and keeps `Blast Powder`, `Flash Powder`, and `Sparkler Dust` completely inert while wet.
   - **Copper Colorant**: `Copper Salt` turns nearby `Flame`, `Spark Ember`, and `Sparkler Dust` fountains vivid emerald-cyan.
   - **Surface-Inward Powder Burning & Smoke**: Dry powders (`Charcoal Dust`, `Coal Dust`, `Wood Sawdust`, `Sulfur Powder`, metal dusts, and pyrotechnics) burn steadily inward only at exposed air/flame surfaces with localized ember glows and release wispy `Soot / Smoke`, rather than flashing or yellowing whole piles at once.
   - **Slow Top-Down Clean Oil Burning**: Hydrocarbon pools burn slowly, calmly, and strictly at air-exposed surfaces with clean flames (no oil gas or smoke buildup) unless mixed with an oxidiser.

---

## 4. Complete Material Catalog (75 Built-In Selectable Items + Unlimited Custom Fluids & 9 Automatic States)

### Category 1: Fuels & Oils (16)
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

### Category 2: Base & Metal Powders (9)
- **Silica Sand** (`SiO₂(p)`) — Non-flammable — `ρ 2.65` • Granular quartz; forms natural cones, sinks in water, fuses into `Lab Glass` at `1,450°C+`.
- **Wood Sawdust** (`Cellulose`) — `Flameability 21/40` — `ρ 0.45` • Combustible wood dust; floats on water and leaves `Wood Ash` + smoke.
- **Coal Dust** (`C(s)`) — `Flameability 10/44` — `ρ 1.35` • Dense carbon dust; sinks in water and sustains `1,380°C` ember combustion when dry.
- **Wood Ash** (`K₂CO₃`) — Non-flammable — `ρ 0.60` • Light ash residue; floats on water.
- **Aluminum Dust** (`Al(p)`) — `Flameability 42/71` — `ρ 2.70` • Glinting metallic powder; sparks at high heat and crafts into `Thermite` or `Sparkler Dust`.
- **Magnesium Grain** (`Mg(p)`) — `Flameability 35/59` — `ρ 1.74` • Bright-burning metal; emits a blinding white `2,650°C` glow and melts steel/basalt.
- **Sulfur Powder** (`S₈(p)`) — `Flameability 19/37` — `ρ 2.07` • Dry yellow crafting powder; burns with a blue-violet flame.
- **Charcoal Dust** (`C(bio)`) — `Flameability 13/43` — `ρ 0.55` • Lightweight carbon crafting dust; floats on water and glows as embers.
- **Copper Salt** (`CuCl₂`) — Non-flammable — `ρ 2.90` • Teal mineral colorant; tints nearby flames and `Sparkler Dust` fountains emerald-cyan.

### Category 3: Oxidisers (7)
- **Hydrox (LH₂/LOX)** (`2H₂ + O₂`) — `Flameability 52/02` — `ρ 0.35` • `CRYOGEN` • Self-oxidising cryogenic propellant (`-190°C`); detonates into white-cyan `Rocket Exhaust`.
- **Liquid Oxygen** (`LOX (O₂)`) — Non-flammable (Oxidiser) — `ρ 1.14` • `CRYOGEN` • Cryogenic oxidiser (`-183°C`); sinks under oils & water and supercharges combustion.
- **H₂O₂ Propellant** (`90% H₂O₂`) — Non-flammable (Oxidiser) — `ρ 1.45` • `AQUEOUS` • Monopropellant; decomposes into hot `Steam` on `Steel` or heat (`140°C+`).
- **Nitromethane** (`CH₃NO₂`) — `Flameability 23/27` — `ρ 1.14` • `HYDROCARBON` • Self-oxidising fuel; burns intensely (`1,850°C`) even inside sealed chambers.
- **Nitric Acid** (`HNO₃`) — Non-flammable (Oxidiser) — `ρ 1.51` • `AQUEOUS` • Hypergolic oxidiser; ignites `Hydrazine` on contact and slowly corrodes `Basalt`/`Steel`.
- **Oxidiser Salt** (`OX-Salt`) — Non-flammable (Oxidiser) — `ρ 2.11` • Crystalline oxidiser powder; boosts adjacent powder burn rate and crafts reactive blends.
- **Iron Oxide Dust** (`Fe₂O₃`) — Non-flammable (Oxidiser) — `ρ 5.24` • Heavy rust-red oxide powder; pairs with `Aluminum Dust` to craft `Thermite Powder`.

### Category 4: Coolants & Heavy Fluids (5)
- **Water** (`H₂O`) — Non-flammable — `ρ 1.00` • `AQUEOUS` • High heat capacity coolant; freezes at `0°C`, boils at `100°C`, extinguishes fire, wets powders inert.
- **Liquid Nitrogen** (`LN₂`) — Non-flammable — `ρ 0.81` • `CRYOGEN` • Extreme `-196°C` cryogen; flash-freezes water and cools lava.
- **Liquid Mercury** (`Hg`) — Non-flammable — `ρ 13.53` • `METAL` • Ultra-dense shimmering liquid metal; sinks beneath `Lava` and conducts heat rapidly (`88%`).
- **Glycerin** (`C₃H₈O₃`) — `Flameability 12/39` — `ρ 1.26` • `AQUEOUS` • Dense syrupy polyol (`viscosity 5`); sinks below water and burns only at very high heat (`160°C+` flash).
- **Superfluid Helium** (`He-II`) — Non-flammable — `ρ 0.125` • `CRYOGEN` • Zero-viscosity `-269°C` quantum cryogen (`98%` conductivity); quenches magma almost instantly.

### Category 5: Reactive & Craft Powders (5)
- **Blast Powder** (`Ox+C+S`) — `Flameability 93/40` — `ρ 1.70` • Fast-burning powder; emits a localized radial shockwave & sparks when dry (inert when wet).
- **Sparkler Dust** (`Ox+Al+Mg`) — `Flameability 24/40` — `ρ 2.05` • Fountain powder; sprays colorful ballistic sparks instead of blasting (inert when wet).
- **Thermite Powder** (`Al+Fe₂O₃`) — `Flameability 27/92` — `ρ 3.80` • Extreme `2,750°C` exothermic blend; requires `Magnesium` or `Igniter Torch` to start, melts `Steel`/`Basalt` and fuses `Sand`.
- **Flash Powder** (`Ox+Mg`) — `Flameability 99/39` — `ρ 1.95` • Fast magnesium-oxidiser blend; creates a bright white-gold flash & pulse (inert when wet).
- **Smoke Flare Dust** (`Ox+S+C+Si`) — `Flameability 16/39` — `ρ 1.65` • Moderated slow-burn pyrotechnic mix producing dense billowing smoke plumes.

### Category 6: Custom Fuels (4)
Default specs before customization (live `Flameability XX/YY` updates automatically when edited in **Custom Fuel Designer**):
- **Custom Blend A** (`Mix-A`) — `Flameability 17/27` — `ρ 0.78` • `HYDROCARBON`
- **Custom Blend B** (`Mix-B`) — `Flameability 15/28` — `ρ 0.85` • `AMPHIPHILIC`
- **Custom Blend C** (`Mix-C`) — `Flameability 14/29` — `ρ 0.94` • `HYDROCARBON`
- **Custom Blend D** (`Mix-D`) — `Flameability 21/26` — `ρ 1.08` • `AMPHIPHILIC` (Oxidiser)

### Category 7: Fire, Sparks & Thermal (6)
- **Lava** (`SiO₂(l)`) — Non-flammable — `ρ 2.80` • `1,150°C` molten rock; ignites fuels, boils water, solidifies into `Basalt Wall` below `650°C`.
- **Flame** (`Plasma`) — Non-flammable — `920°C` rising fire; boils water on contact and ignites flammable materials past their flash point.
- **Blue Plasma Flame** (`O₂-Flame`) — Non-flammable — `1,650°C` intense oxygen-rich blue flame element; rapidly melts `Tin Powder`, ignites `Thermite`, and boils water.
- **Emerald Chem Flame** (`Cu/B-Flame`) — Non-flammable — `1,350°C` copper-boron chemical flame element; burns vivid emerald-green.
- **Igniter Torch** (`1800°C`) — Non-flammable — Fixed `1,800°C` solid heater block for boilers, nozzles, and high-temp ignition.
- **Spark Ember** (`Spark`) — Non-flammable — Ballistic `1,450°C` glowing ember that arcs under gravity, bounces off walls, and lights metals & powders.

### Category 8: Walls & Solids (12)
- **Solid Concrete** (`CaSiO₃`) — Non-flammable — Color-customizable structural concrete wall (only Concrete supports color customization; defaults to gray). Melts above `1,650°C`.
- **Brick Wall** (`Al₂O₃·SiO₂`) — Non-flammable — Kiln-fired masonry terracotta brick wall with mortar pattern; melts into `Lava` above `1,520°C`.
- **Indestructible** (`Absolute`) — Non-flammable — Unbreakable armored barrier immune to blasts, `Nitric Acid`, thermite, lava, and all temperatures (use Eraser to remove).
- **Wood Plank** (`Timber`) — `Flameability 11/45` — Structural timber barrier that holds liquids dry until lit by fire or lava, burning steadily into `Wood Ash` & `Charcoal Dust`.
- **Exploder Block** (`HE-Core`) — `Flameability 76/34` — Programmable high-explosive solid block (defaults shown; editable **Explosiveness `1–10`** and **Lighting-Up Sensitivity `1–10`** update its live `Flameability XX/YY`).
- **Thermal Ceramic** (`ZrO₂-Tile`) — Non-flammable — Aerospace `1%` conductivity thermal insulator tile; resists `Nitric Acid` and withstands up to `2,500°C`.
- **Copper Pipe Wall** (`Cu(s)`) — Non-flammable — `98%` conductivity copper exchanger wall; conducts heat faster than steel, tints flames emerald-green, and melts at `1,085°C`.
- **Obsidian** (`Volcanic`) — Non-flammable — Blast-resistant dark volcanic mineral wall; holds molten `Lava` safely up to `1,650°C`.
- **Basalt Wall** (`SiO₂(s)`) — Non-flammable — Stone tank/nozzle wall; melts into `Lava` above `1,280°C`.
- **Steel Conductor** (`Fe-C`) — Non-flammable — `92%` conductivity alloy wall; transfers heat rapidly across walls and decomposes `H₂O₂`.
- **Lab Glass** (`Borosilicate`) — Non-flammable — `5%` conductivity insulated glass; resists `Nitric Acid` corrosion.
- **Ice** (`H₂O(s)`) — Non-flammable — Frozen `-15°C` barrier; melts into `Water` above `1°C`.

### Category 9: Chemical & Radioactive Elements (11)
- **Uranium-235** (`²³⁵U`) — Non-flammable — `ρ 19.10` • Ultra-dense radioactive fissile metal; clusters self-heat up to `2,200°C`, boil water, and emit ionizing `Radiation Particle` rays & sparks (shielded by `Lead Shield`).
- **Plutonium-239** (`²³⁹Pu`) — Non-flammable — `ρ 19.86` • Supercritical actinide; surges with Cherenkov cyan fission heat (`2,850°C`) and intense `Radiation Particle` rays & sparks (shielded by `Lead Shield`).
- **Radium-226** (`²²⁶Ra`) — Non-flammable — `ρ 5.50` • Radioluminescent element; glows neon green and emits steady decay warmth, green radiation sparks, and `Radiation Particle` rays.
- **Solid Aluminum** (`Al(s)`) — Non-flammable — `ρ 2.70` • Lightweight structural metal solid (`88%` thermal conductivity); melts cleanly at `660°C` into `Molten Metal` and cools back to `Solid Aluminum`.
- **Solid Sodium** (`Na(s)`) — `Flameability 18/35` — `ρ 0.97` • Solid reactive alkali metal block; melts at `98°C` and reacts violently with `Water`, `Ice`, `Steam`, or acids with golden shockwaves & sparks.
- **Solid Potassium** (`K(s)`) — `Flameability 21/32` — `ρ 0.86` • Ultra-reactive silvery-lilac solid alkali metal; melts at `63°C` and erupts violently with lilac-violet flames on `Water` or acid contact.
- **Tin Powder** (`Sn`) — Non-flammable — `ρ 7.31` • Silvery low-melting metal powder; melts cleanly into liquid `Molten Tin` at `232°C` and freezes solid again below `228°C`.
- **Sodium** (`Na`) — `Flameability 29/35` — `ρ 0.97` • Reactive alkali metal powder; barely floats on `Water` and pops explosively with golden sparks on Water or acid contact.
- **Lithium** (`Li`) — `Flameability 24/40` — `ρ 0.53` • Lightest solid metal; floats high on oils & `Water`, fizzing crimson-magenta flames upon touching Water.
- **White Phosphorus** (`P₄`) — `Flameability 22/27` — `ρ 1.82` • Pyrophoric waxy element; auto-ignites spontaneously above `34°C` with thick smoke unless stored under `Water`.
- **Lead Shield** (`Pb`) — Non-flammable wall — `ρ 11.34` • Heavy radiation shielding metal wall; blocks 100% of `Radiation Particle` rays & radioactive sparks and damps fission heat.

### Automatic & Tool-Placed Simulation States (9 Non-Palette States)
- **Vacuum / Air** (`N₂/O₂`): Empty chamber air supplying surface oxygen.
- **Steam** (`H₂O(g)`): Rising water vapor that condenses back into falling `Water` below `96°C`.
- **Molten Metal** (`M(l)`): Liquid molten metal (`Steel`, `Copper`, `Lead`, `Uranium`, `Plutonium`, `Radium`, `Solid Aluminum`, `Aluminum Dust`, `Magnesium Grain`, `Solid Sodium`, `Solid Potassium`, `Sodium`, `Lithium`) preserving its exact source metal and cooling straight back into that original metal.
- **Molten Tin** (`Sn(l)`): Liquid molten silver-pewter metal formed when `Tin Powder` is heated above `232°C`; solidifies back below `228°C`.
- **Soot / Smoke** (`C(s)+CO₂`): Rising exhaust from pyrotechnics, combustible powder dusts, smoke flares, wood, and phosphorus that vents cleanly past open borders.
- **Rocket Exhaust** (`Plasma Jet`): `2,200°C` propulsion plume from `Hydrox`, `Hydrazine`, and `LOX`.
- **Cryo Vapor** (`Cold Gas`): Chilled mist drifting from `LN₂`, `LOX`, and `Superfluid Helium`.
- **Fluid/Powder Tap** (`Tap`): Yellow valve block placed by the **Tap** tool that continuously emits its assigned fluid or powder.
- **Radiation Particle** (`α/β/γ`): High-energy straight-line ionizing particle emitted by `Uranium-235`, `Plutonium-239`, and `Radium-226`; heats matter on contact and is 100% absorbed by `Lead Shield`.

---

## 5. Powder Crafting Combos (Auto Powder Mix & Natural Blending)

When base powders settle together dry (with **Blend & Craft** active or poured together naturally), they combine into reactive blends:

1. **Blast Powder** (`Flameability 93/40`): **75%** `Oxidiser Salt` + **15%** `Charcoal Dust` + **10%** `Sulfur Powder`
2. **Sparkler Dust** (`Flameability 24/40`): **50%** `Oxidiser Salt` + **25%** `Aluminum Dust` + **15%** `Magnesium Grain` + **10%** `Copper Salt`
3. **Thermite Powder** (`Flameability 27/92`): **75%** `Iron Oxide Dust` + **25%** `Aluminum Dust`
4. **Flash Powder** (`Flameability 99/39`): **60%** `Oxidiser Salt` + **40%** `Magnesium Grain`
5. **Smoke Flare Dust** (`Flameability 16/39`): **45%** `Oxidiser Salt` + **25%** `Sulfur Powder` + **20%** `Charcoal Dust` + **10%** `Silica Sand`

---

## 6. Example Build Blueprints (How to Make Things)

- **Steam Boiler Engine**: Build a `Basalt Wall` bottom chamber containing `Igniter Torch` + `Lava`. Place a horizontal `Steel Conductor` floor above it (acting as a heat exchanger), then fill the upper tank with `Water`. Watch water boil to `Steam`, rise, cool at the top, and rain back down in a closed cycle!
- **Bipropellant Rocket Nozzle**: Draw a `Basalt Wall` converging-diverging nozzle (`V` throat widening at the bottom). Put `Kerosene (RP-1)` and `Liquid Oxygen` in twin upper tanks separated by a thin `Steel Conductor` divider, place two `Igniter Torch` cells near the throat, and watch `Rocket Exhaust` shoot downward.
- **Sand-to-Glass Kiln**: Fill a `Basalt Wall` crucible with `Silica Sand`, layer `Thermite Powder` + a pinch of `Magnesium Grain` on top, and ignite with `Igniter Torch` or `Spark Ember`. Once heat passes `1,450°C`, the sand fuses permanently into solid `Lab Glass`.
- **Emerald Sparkler Fountain**: Pour `Sparkler Dust` into a wide shallow `Basalt Wall` tray, dust a rim of `Copper Salt` on top, and touch one corner with `Flame` for a cascading emerald-cyan spark fountain.
- **Nuclear Steam Reactor**: Build a `Lead Shield` outer shell with a `Steel Conductor` inner heat-exchanger tank filled with `Water`. Drop a cluster of `Uranium-235` or `Plutonium-239` in the core chamber—watch critical fission boil the upper tank to `Steam` while `Lead Shield` keeps stray radiation contained!
- **9-Layer Density Tower**: Build a tall `Lab Glass` column and pour `Liquid Mercury`, `H₂O₂ Propellant`, `Glycerin`, `Water`, `Crude Oil`, `Kerosene`, `Petrol`, `Liquid Propane`, and `Charcoal Dust` (or use **Auto-Pour Fluids** in Sequential Drop mode) to watch every layer sort cleanly by density.
"""
}

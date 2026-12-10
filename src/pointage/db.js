import { initializeApp, getApps, getApp } from "firebase/app";
import { getDatabase, ref, get, set, update, remove, onValue } from "firebase/database";
import { firebaseConfig } from "../firebaseConfig.js";
import { SEED_EMPLOYES, SEED_PLANNING } from "./seed.js";
import { iso, mondayOf, planToType } from "./time.js";

const app = getApps().length ? getApp() : initializeApp(firebaseConfig);
const db = getDatabase(app);
const ROOT = "pointage";

// Structure dans Firebase :
// pointage/config            { pinGerant }
// pointage/employes/{id}     { nom, prenom, pin, contrat }
// pointage/planningType/{id}       { days } — semaine type, répétée toutes les semaines
// pointage/planning/{lundi}/{id}   { days: [7 jours {m:{d,f}, s:{d,f}, abs}] } — exceptions d'une semaine précise
// pointage/pointages/{lundi}/{id}  { days, minutes, commentaire, signature (PNG), signeLe }

const p = (...parts) => [ROOT, ...parts].join("/");

export function listen(path, cb) {
  return onValue(ref(db, p(path)), (snap) => cb(snap.exists() ? snap.val() : null));
}

export async function read(path) {
  const snap = await get(ref(db, p(path)));
  return snap.exists() ? snap.val() : null;
}

export async function readAll() {
  const snap = await get(ref(db, ROOT));
  return snap.exists() ? snap.val() : null;
}

export const writeAll = (value) => set(ref(db, ROOT), value);

export const write = (path, value) => set(ref(db, p(path)), value);
export const patch = (path, value) => update(ref(db, p(path)), value);
export const del = (path) => remove(ref(db, p(path)));

/** Remplit la base au premier lancement, puis applique les mises à jour de structure (une seule fois chacune). */
export async function seedIfEmpty() {
  const existing = await read("employes");
  if (!existing) {
    const employes = {};
    SEED_EMPLOYES.forEach(({ id, ...e }) => (employes[id] = e));
    await write("employes", employes);
    // Semaine type = planning Excel de novembre (identique toutes les semaines)
    const first = SEED_PLANNING[Object.keys(SEED_PLANNING).sort()[0]];
    await write("planningType", first);
    const cfg = await read("config");
    await patch("config", { ...(cfg ? {} : { pinGerant: "1234" }), migGerant: true, migType: true });
    return;
  }
  const cfg = (await read("config")) || {};

  // Baran KOPAR est le gérant -> hors paie (modifiable ensuite dans Salariés)
  if (!cfg.migGerant) {
    if (existing.KOPAR_BARAN && existing.KOPAR_BARAN.horsPaie === undefined) await write("employes/KOPAR_BARAN/horsPaie", true);
    await patch("config", { migGerant: true });
  }

  // Passage à la « semaine type » : on la crée à partir du planning le plus récent,
  // puis on supprime les semaines qui lui sont identiques (elles la suivent automatiquement).
  if (!cfg.migType) {
    const planning = (await read("planning")) || {};
    const existingType = await read("planningType");
    const { type, upd } = planToType({ employes: existing, planning, type: existingType, today: iso(mondayOf(new Date())), fallback: Object.values(SEED_PLANNING)[0] });
    if (!existingType) await write("planningType", type);
    if (Object.keys(upd).length) await patch("planning", upd);
    await patch("config", { migType: true });
  }
}

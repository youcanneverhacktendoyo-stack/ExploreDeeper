#!/usr/bin/env node
const fs = require('fs');
const path = require('path');
const output = path.resolve(__dirname, '../app/src/main/assets/audio');
const rate = 48000;
fs.mkdirSync(output, { recursive: true });

function wav(name, seconds, sample) {
  const count = Math.floor(rate * seconds);
  const dataSize = count * 2;
  const buffer = Buffer.alloc(44 + dataSize);
  buffer.write('RIFF', 0);
  buffer.writeUInt32LE(36 + dataSize, 4);
  buffer.write('WAVEfmt ', 8);
  buffer.writeUInt32LE(16, 16);
  buffer.writeUInt16LE(1, 20);
  buffer.writeUInt16LE(1, 22);
  buffer.writeUInt32LE(rate, 24);
  buffer.writeUInt32LE(rate * 2, 28);
  buffer.writeUInt16LE(2, 32);
  buffer.writeUInt16LE(16, 34);
  buffer.write('data', 36);
  buffer.writeUInt32LE(dataSize, 40);
  let seed = 0x12345678;
  const random = () => {
    seed ^= seed << 13;
    seed ^= seed >>> 17;
    seed ^= seed << 5;
    return (seed >>> 0) / 0xffffffff * 2 - 1;
  };
  for (let index = 0; index < count; index++) {
    const time = index / rate;
    const fade = Math.min(1, time / 0.035, (seconds - time) / 0.055);
    const signal = Math.tanh(sample(time, random)) * Math.max(0, fade);
    buffer.writeInt16LE(Math.round(signal * 32767), 44 + index * 2);
  }
  fs.writeFileSync(path.join(output, name), buffer);
}

function filteredNoise(cutoff) {
  const alpha = 1 - Math.exp(-2 * Math.PI * cutoff / rate);
  let low = 0;
  return random => {
    low += alpha * (random() - low);
    return low;
  };
}

function transient(time, duration, attack = 0.008) {
  if (time < 0 || time > duration) return 0;
  return Math.min(1, time / attack) * Math.exp(-time * 7 / duration);
}

function drip(time, delay, pitch) {
  const local = time - delay;
  return transient(local, 0.42) * Math.sin(2 * Math.PI * (pitch * local - local * local * 170));
}

const abyssNoise = filteredNoise(220);
wav('abyss_ambience.wav', 24, (time, random) => {
  const breathe = 0.6 + 0.4 * Math.sin(time * Math.PI / 12) ** 2;
  return abyssNoise(random) * 0.16 * breathe + Math.sin(time * Math.PI * 2 * 43) * 0.008;
});
const windNoise = filteredNoise(1300);
wav('surface_wind.wav', 18, (time, random) => {
  const gust = 0.2 + 0.8 * Math.sin(time * Math.PI / 6 + 0.4) ** 4;
  return windNoise(random) * 0.22 * gust;
});
wav('cave_drips.wav', 18, time => {
  let value = 0;
  for (const [delay, pitch] of [[1.1, 970], [3.75, 1130], [7.2, 850], [11.6, 1040], [15.25, 910]]) {
    value += drip(time, delay, pitch) * 0.18;
    value += drip(time, delay + 0.17, pitch * 0.83) * 0.055;
    value += drip(time, delay + 0.38, pitch * 0.7) * 0.018;
  }
  return value;
});
const rumbleNoise = filteredNoise(90);
wav('deep_rumble.wav', 20, (time, random) => {
  const surge = 0.55 + 0.45 * Math.sin(time * Math.PI / 10) ** 2;
  return rumbleNoise(random) * 0.26 * surge + Math.sin(time * Math.PI * 2 * 49) * 0.013 * surge;
});
const creakNoise = filteredNoise(600);
wav('mine_creaks.wav', 15, (time, random) => {
  const local = time % 5;
  const envelope = transient(local - 0.7, 1.1, 0.11);
  return envelope * (creakNoise(random) * 0.24 + Math.sin(2 * Math.PI * (130 * local + 9 * Math.sin(local * 3))) * 0.045);
});
const spikeNoise = filteredNoise(2600);
wav('trap_spike.wav', 2.4, (time, random) => {
  const local = time % 1.2;
  return transient(local - 0.07, 0.23) * (spikeNoise(random) * 0.28 + Math.sin(2 * Math.PI * 330 * local) * 0.065);
});
const chainNoise = filteredNoise(1900);
wav('trap_pendulum.wav', 3.2, (time, random) => {
  const pass = Math.max(0, Math.sin(time * Math.PI / 1.6)) ** 6;
  return pass * (chainNoise(random) * 0.18 + Math.sin(time * Math.PI * 2 * 180) * 0.025);
});
const flameNoise = filteredNoise(1700);
wav('trap_flame.wav', 2.4, (time, random) => {
  const active = time - 0.45;
  const burst = active > 0 && active < 0.8 ? Math.sin(Math.PI * active / 0.8) ** 2 : 0;
  const warning = time < 0.45 ? Math.sin(Math.PI * time / 0.45) ** 2 * 0.055 : 0;
  return flameNoise(random) * (0.34 * burst + warning);
});
const frostNoise = filteredNoise(3500);
wav('trap_frost.wav', 3.2, (time, random) => {
  const envelope = transient(time - 0.25, 0.65, 0.045) + transient(time - 1.95, 0.5, 0.035);
  return envelope * (frostNoise(random) * 0.15 + Math.sin(time * Math.PI * 2 * 1430) * 0.025);
});
const lavaNoise = filteredNoise(420);
wav('trap_lava.wav', 2.8, (time, random) => {
  const envelope = transient(time - 0.35, 0.65, 0.09) + transient(time - 1.7, 0.55, 0.07);
  return lavaNoise(random) * 0.32 * envelope;
});
const fallingNoise = filteredNoise(2100);
wav('fall_wind.wav', 8, (time, random) => {
  const movement = 0.7 + Math.sin(time * Math.PI / 2) * 0.12;
  return fallingNoise(random) * 0.22 * movement;
});
for (const [name, centered] of [['landing_soft.wav', false], ['landing_centered.wav', true]]) {
  const grit = filteredNoise(2200);
  wav(name, 0.7, (time, random) => {
    const thump = Math.sin(2 * Math.PI * (105 * time - 30 * time * time)) * transient(time, 0.28) * 0.35;
    const dust = grit(random) * transient(time - 0.035, 0.5, 0.025) * 0.32;
    const reward = centered ? Math.sin(2 * Math.PI * 660 * time) * transient(time - 0.09, 0.35, 0.015) * 0.085 : 0;
    return thump + dust + reward;
  });
}
const impactNoise = filteredNoise(1400);
wav('player_hit.wav', 0.5, (time, random) =>
  transient(time, 0.38) * (impactNoise(random) * 0.4 + Math.sin(time * Math.PI * 2 * 145) * 0.2));
wav('shield_block.wav', 0.65, time =>
  transient(time, 0.55) * (Math.sin(time * Math.PI * 2 * 740) * 0.14 + Math.sin(time * Math.PI * 2 * 1110) * 0.055));
const ropeNoise = filteredNoise(2400);
wav('rope_rescue.wav', 0.7, (time, random) =>
  ropeNoise(random) * transient(time, 0.2) * 0.36 + Math.sin(time * Math.PI * 2 * 190) * transient(time - 0.14, 0.36) * 0.17);
wav('pickup_chime.wav', 0.85, time =>
  Math.sin(time * Math.PI * 2 * 660) * transient(time, 0.55, 0.015) * 0.13 +
  Math.sin(time * Math.PI * 2 * 880) * transient(time - 0.11, 0.65, 0.02) * 0.11);
wav('run_start.wav', 0.65, time =>
  Math.sin(2 * Math.PI * (300 * time + 300 * time * time)) * transient(time, 0.55, 0.025) * 0.17);
wav('run_failure.wav', 1.1, time =>
  Math.sin(2 * Math.PI * (310 * time - 85 * time * time)) * transient(time, 1, 0.03) * 0.17);
const fractureNoise = filteredNoise(2800);
wav('cover_break.wav', 1.15, (time, random) =>
  fractureNoise(random) * (transient(time, .24) * .55 + transient(time - .12, .75) * .25) +
  Math.sin(time * Math.PI * 2 * 82) * transient(time, .65) * .28);
const diveNoise = filteredNoise(1700);
wav('rocket_dive.wav', 1.1, (time, random) => {
  const envelope = Math.sin(Math.min(1, time / 1.1) * Math.PI) ** 1.4;
  return envelope * (diveNoise(random) * .5 + Math.sin(time * Math.PI * 2 * 78) * .10);
});
wav('guardian_activate.wav', 1.0, (time, random) => {
  const envelope = Math.sin(Math.PI * time) ** 2;
  const shimmer = Math.sin(time * Math.PI * 2 * 330) * .12 + Math.sin(time * Math.PI * 2 * 495) * .08;
  return envelope * (shimmer + (random() * 2 - 1) * .025);
});
console.log(`Generated deterministic 48 kHz mono effects in ${output}`);

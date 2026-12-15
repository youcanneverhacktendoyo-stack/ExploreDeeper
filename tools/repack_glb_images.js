#!/usr/bin/env node
const fs = require('fs');
const path = require('path');

const [source, output, replacementsDir] = process.argv.slice(2);
if (!source || !output || !replacementsDir) {
  throw new Error('usage: repack_glb_images.js <source.glb> <output.glb> <replacement-dir>');
}
const bytes = fs.readFileSync(source);
const jsonLength = bytes.readUInt32LE(12);
const json = JSON.parse(bytes.subarray(20, 20 + jsonLength).toString());
const binHeader = 20 + jsonLength;
const binLength = bytes.readUInt32LE(binHeader);
const bin = bytes.subarray(binHeader + 8, binHeader + 8 + binLength);
const imageByView = new Map((json.images || []).map((image, index) => [image.bufferView, index]));
const chunks = [];
let offset = 0;
for (let index = 0; index < json.bufferViews.length; index++) {
  const view = json.bufferViews[index];
  const imageIndex = imageByView.get(index);
  let data;
  if (imageIndex === undefined) {
    data = bin.subarray(view.byteOffset || 0, (view.byteOffset || 0) + view.byteLength);
  } else {
    const extension = json.images[imageIndex].mimeType === 'image/jpeg' ? 'jpg' : 'png';
    data = fs.readFileSync(path.join(replacementsDir, `image_${imageIndex}.${extension}`));
  }
  view.byteOffset = offset;
  view.byteLength = data.length;
  chunks.push(data);
  offset += data.length;
  const padding = (4 - (offset % 4)) % 4;
  if (padding) { chunks.push(Buffer.alloc(padding)); offset += padding; }
}
json.buffers[0].byteLength = offset;
let jsonBytes = Buffer.from(JSON.stringify(json));
const jsonPadding = (4 - (jsonBytes.length % 4)) % 4;
if (jsonPadding) jsonBytes = Buffer.concat([jsonBytes, Buffer.alloc(jsonPadding, 0x20)]);
const binary = Buffer.concat(chunks);
const header = Buffer.alloc(12);
header.writeUInt32LE(0x46546c67, 0);
header.writeUInt32LE(2, 4);
header.writeUInt32LE(12 + 8 + jsonBytes.length + 8 + binary.length, 8);
const jsonHeader = Buffer.alloc(8);
jsonHeader.writeUInt32LE(jsonBytes.length, 0);
jsonHeader.writeUInt32LE(0x4e4f534a, 4);
const binaryHeader = Buffer.alloc(8);
binaryHeader.writeUInt32LE(binary.length, 0);
binaryHeader.writeUInt32LE(0x004e4942, 4);
fs.writeFileSync(output, Buffer.concat([header, jsonHeader, jsonBytes, binaryHeader, binary]));
console.log(`${source} -> ${output} (${bytes.length} -> ${fs.statSync(output).size} bytes)`);

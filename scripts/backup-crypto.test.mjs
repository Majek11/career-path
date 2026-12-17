import test from "node:test";
import assert from "node:assert/strict";
import { openBackup, sealBackup } from "./backup-crypto.mjs";

test("backup encryption round-trip and authenticated tamper rejection", () => {
  const master = Buffer.alloc(32, 0x5a);
  const synthetic = Buffer.from("synthetic recovery sentinel only");
  const sealed = sealBackup(synthetic, master, Buffer.alloc(12, 0x2a));
  assert.deepEqual(openBackup(sealed, master), synthetic);
  const tampered = Buffer.from(sealed);
  tampered[20] ^= 1;
  assert.throws(() => openBackup(tampered, master));
  assert.throws(() => openBackup(sealed, Buffer.alloc(32, 0x6b)));
});

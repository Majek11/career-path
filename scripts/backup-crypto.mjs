import { createCipheriv, createDecipheriv, createHmac, randomBytes } from "node:crypto";

export const BACKUP_MAGIC = Buffer.from("CAREERB1");

export function deriveBackupKey(master, purpose) {
  return createHmac("sha256", master).update(purpose).digest();
}

export function sealBackup(plain, master, nonce = randomBytes(12)) {
  const cipher = createCipheriv("aes-256-gcm", deriveBackupKey(master, "backup-encryption-v1"), nonce);
  cipher.setAAD(BACKUP_MAGIC);
  return Buffer.concat([BACKUP_MAGIC, nonce, cipher.update(plain), cipher.final(), cipher.getAuthTag()]);
}

export function openBackup(file, master) {
  if (file.length < 36 || !file.subarray(0, 8).equals(BACKUP_MAGIC)) throw new Error("Backup format is invalid");
  const nonce = file.subarray(8, 20);
  const tag = file.subarray(-16);
  const decipher = createDecipheriv("aes-256-gcm", deriveBackupKey(master, "backup-encryption-v1"), nonce);
  decipher.setAAD(BACKUP_MAGIC);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(file.subarray(20, -16)), decipher.final()]);
}

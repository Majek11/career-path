package career;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import tools.jackson.databind.json.JsonMapper;

/** Operator-only, encrypted UUID tombstones for backup restoration. */
final class DeletionLedger {
  private static final byte[] MAGIC="CARDEL01".getBytes(StandardCharsets.US_ASCII);
  private static final JsonMapper JSON=JsonMapper.builder().build();
  private record Snapshot(int version,String exportedAt,List<String> accountIds) {}

  static void run(String[] args) throws Exception {
    if(args.length!=2 || !(args[0].equals("export-deletions") || args[0].equals("reconcile-deletions")))
      throw new IllegalArgumentException("Expected export-deletions or reconcile-deletions with an external file path");
    byte[] master=masterKey();
    if(args[0].equals("export-deletions")) export(args[1],master);
    else reconcile(args[1],master);
  }

  private static void export(String raw,byte[] key) throws Exception {
    Path target=externalPath(raw);
    if(Files.exists(target)) throw new IllegalArgumentException("Deletion ledger destination already exists");
    List<String> ids=new ArrayList<>();
    try(Connection c=migrationConnection(); Statement s=c.createStatement(); ResultSet r=s.executeQuery("select account from account_deletion_ledger order by account")) {
      while(r.next()) ids.add(r.getObject(1,UUID.class).toString());
    }
    byte[] plain=JSON.writeValueAsBytes(new Snapshot(1,Instant.now().toString(),List.copyOf(ids)));
    byte[] sealed=encrypt(plain,key);
    if (Files.getFileStore(target.getParent()).supportsFileAttributeView("posix"))
      Files.createFile(target, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")
      ));
    else Files.createFile(target);
    try { Files.write(target,sealed,StandardOpenOption.WRITE); }
    catch(Exception e) { Files.deleteIfExists(target); throw e; }
    System.out.println("Wrote authenticated encrypted deletion ledger ("+ids.size()+" entries).");
  }

  private static void reconcile(String raw,byte[] key) throws Exception {
    Path source=externalPath(raw);
    long length=Files.size(source);
    if(length<36 || length>10_485_760) throw new IllegalArgumentException("Deletion ledger file size is invalid");
    byte[] plain=decrypt(Files.readAllBytes(source),key);
    Snapshot data=JSON.readValue(plain,Snapshot.class);
    if(data.version()!=1 || data.accountIds()==null || data.accountIds().size()>100_000) throw new IllegalArgumentException("Deletion ledger format is invalid");
    Set<UUID> ids=new LinkedHashSet<>();
    for(String id:data.accountIds()) if(!ids.add(UUID.fromString(id))) throw new IllegalArgumentException("Duplicate deletion identifier");
    int removed=0;
    try(Connection c=migrationConnection()) {
      c.setAutoCommit(false);
      try(PreparedStatement d=c.prepareStatement("delete from accounts where id=?")) {
        for(UUID id:ids) { d.setObject(1,id); removed+=d.executeUpdate(); }
        c.commit();
      } catch(Exception e) { c.rollback(); throw e; }
    }
    System.out.println("Reconciled "+ids.size()+" deletion tombstones; removed "+removed+" restored account rows.");
  }

  private static byte[] encrypt(byte[] plain,byte[] master) throws GeneralSecurityException {
    byte[] nonce=new byte[12]; new java.security.SecureRandom().nextBytes(nonce);
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(derive(master,"career-deletion-encryption-v1"),"AES"),new GCMParameterSpec(128,nonce));
    cipher.updateAAD(MAGIC);
    byte[] sealed=cipher.doFinal(plain),out=new byte[MAGIC.length+nonce.length+sealed.length];
    System.arraycopy(MAGIC,0,out,0,MAGIC.length); System.arraycopy(nonce,0,out,MAGIC.length,nonce.length); System.arraycopy(sealed,0,out,MAGIC.length+nonce.length,sealed.length);
    return out;
  }

  private static byte[] decrypt(byte[] file,byte[] master) throws GeneralSecurityException {
    if(file.length<36 || !Arrays.equals(Arrays.copyOf(file,MAGIC.length),MAGIC)) throw new IllegalArgumentException("Deletion ledger format is invalid");
    byte[] nonce=Arrays.copyOfRange(file,MAGIC.length,MAGIC.length+12),sealed=Arrays.copyOfRange(file,MAGIC.length+12,file.length);
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(derive(master,"career-deletion-encryption-v1"),"AES"),new GCMParameterSpec(128,nonce));
    cipher.updateAAD(MAGIC);
    return cipher.doFinal(sealed);
  }

  private static byte[] derive(byte[] master,String purpose) throws GeneralSecurityException {
    Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(master,"HmacSHA256"));
    return mac.doFinal(purpose.getBytes(StandardCharsets.UTF_8));
  }

  private static byte[] masterKey() {
    String value=System.getenv("BACKUP_ENCRYPTION_KEY");
    if(value==null || !value.matches("[a-fA-F0-9]{64,128}")) throw new IllegalStateException("BACKUP_ENCRYPTION_KEY must be supplied as 32 or 64 random bytes in hex");
    return HexFormat.of().parseHex(value);
  }

  private static Connection migrationConnection() throws SQLException {
    String url=System.getenv("DB_URL"),user=System.getenv("MIGRATION_USER"),password=System.getenv("MIGRATION_PASSWORD");
    if(url==null || user==null || password==null) throw new IllegalStateException("Migration database credentials are required for this operator command");
    return DriverManager.getConnection(url,user,password);
  }

  private static Path externalPath(String value) throws Exception {
    Path path=Path.of(value).toAbsolutePath().normalize();
    Path cwd=Path.of("").toAbsolutePath().normalize().toRealPath();
    if(path.getParent()==null || !Files.isDirectory(path.getParent())) throw new IllegalArgumentException("Deletion ledger parent directory must already exist");
    Path parent=path.getParent().toRealPath();
    if(parent.startsWith(cwd)) throw new IllegalArgumentException("Store deletion ledgers outside the repository");
    return parent.resolve(path.getFileName());
  }
}

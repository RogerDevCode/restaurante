package com.restaurante.launcher;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Endurece permisos de archivos sensibles (.env, respaldos) tanto en Windows NTFS como en POSIX.
 * En Windows purga todas las reglas heredadas y explícitas previas, dejando solo propietario actual,
 * SYSTEM (S-1-5-18) y Administradores (S-1-5-32-544).
 */
public final class ProtectorAclNtfs {

    private static final Set<PosixFilePermission> PERMISOS_POSIX_ESTRICTOS = EnumSet.of(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE
    );

    private ProtectorAclNtfs() {
    }

    public static void proteger(Path archivo) throws IOException {
        Objects.requireNonNull(archivo, "archivo es obligatorio");
        if (!Files.exists(archivo)) {
            throw new IOException("No existe el archivo a proteger: " + archivo);
        }

        if (!BuscadorJava21.esWindows()) {
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(archivo, PERMISOS_POSIX_ESTRICTOS);
            }
            return;
        }

        AclFileAttributeView aclView = Files.getFileAttributeView(archivo, AclFileAttributeView.class);
        if (aclView == null) {
            throw new IOException("El sistema de archivos no soporta ACL NTFS para: " + archivo);
        }

        UserPrincipal owner = aclView.getOwner();
        if (owner == null) {
            owner = Files.getOwner(archivo);
        }
        UserPrincipalLookupService lookup = archivo.getFileSystem().getUserPrincipalLookupService();

        List<AclEntry> nuevasReglas = new ArrayList<>();
        nuevasReglas.add(crearControlTotal(owner));
        UserPrincipal system = buscarPrincipal(lookup, "NT AUTHORITY\\SYSTEM", "SYSTEM");
        if (system != null) {
            nuevasReglas.add(crearControlTotal(system));
        }
        UserPrincipal admins = buscarPrincipal(lookup, "BUILTIN\\Administrators", "BUILTIN\\Administradores");
        if (admins != null) {
            nuevasReglas.add(crearControlTotal(admins));
        }

        // Si no se resolvió ningún grupo estándar por nombre localizado, aplicar SIDs bien conocidos con icacls.
        if (system == null || admins == null) {
            aplicarConIcaclsFallback(archivo, owner);
            return;
        }

        aclView.setAcl(nuevasReglas);
    }

    private static AclEntry crearControlTotal(UserPrincipal principal) {
        return AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(principal)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                .build();
    }

    private static UserPrincipal buscarPrincipal(UserPrincipalLookupService lookup, String... candidatos) {
        for (String candidato : candidatos) {
            try {
                return lookup.lookupPrincipalByName(candidato);
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static void aplicarConIcaclsFallback(Path archivo, UserPrincipal owner) throws IOException {
        List<String> cmd = new ArrayList<>();
        cmd.add("icacls");
        cmd.add(archivo.toAbsolutePath().normalize().toString());
        cmd.add("/inheritance:r");
        cmd.add("/grant:r");
        cmd.add("*S-1-5-18:(F)");
        cmd.add("/grant:r");
        cmd.add("*S-1-5-32-544:(F)");
        if (owner != null && owner.getName() != null && !owner.getName().isBlank()) {
            cmd.add("/grant:r");
            cmd.add(owner.getName() + ":(F)");
        }
        Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        try {
            int exit = proc.waitFor();
            if (exit != 0) {
                String salida = new String(proc.getInputStream().readAllBytes());
                throw new IOException("icacls devolvió código " + exit + ": " + salida.trim());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Protección ACL interrumpida", ex);
        }
    }
}

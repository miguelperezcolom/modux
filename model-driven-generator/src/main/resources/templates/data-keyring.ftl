    /** Read-once key snapshot. Rotation installs a new snapshot on restart. */
    private static final class DataKeyring {
        static final String PREFIX = "modux:v1:";
        private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper()
                .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        private final java.security.SecureRandom random = new java.security.SecureRandom();
        private final java.util.Map<String, javax.crypto.SecretKey> keys = new java.util.HashMap<>();
        private final String active;
        private final String purpose;

        DataKeyring(String path, String purpose, java.nio.file.OpenOption... options) {
            this.purpose = purpose;
            try (var input = java.nio.file.Files.newInputStream(java.nio.file.Path.of(path), options)) {
                var config = JSON.readTree(input);
                active = config.required("active").textValue();
                var entries = config.required("keys").fields();
                while (entries.hasNext()) {
                    var entry = entries.next();
                    byte[] key = java.util.Base64.getDecoder().decode(entry.getValue().textValue());
                    if (key.length != 32 || !entry.getKey().matches("[A-Za-z0-9_-]{1,64}")) {
                        throw new IllegalArgumentException();
                    }
                    keys.put(entry.getKey(), new javax.crypto.spec.SecretKeySpec(key, "AES"));
                }
                if (!keys.containsKey(active)) throw new IllegalArgumentException();
            } catch (java.io.IOException | RuntimeException invalid) {
                // A parser exception can include a fragment of the secret file.
                throw new IllegalStateException("Cannot load " + purpose + " keyring");
            }
        }

        private javax.crypto.Cipher cipher(int mode, String alias, byte[] iv, Object[] context)
                throws java.security.GeneralSecurityException, java.io.IOException {
            var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, keys.get(alias), new javax.crypto.spec.GCMParameterSpec(128, iv));
            // Preserve the original v1 outbox associated data layout.
            var aad = new java.util.ArrayList<Object>();
            aad.add(PREFIX);
            java.util.Collections.addAll(aad, context);
            aad.add(alias);
            cipher.updateAAD(JSON.writeValueAsBytes(aad));
            return cipher;
        }

        String seal(Object[] context, String... fields) {
            try {
                byte[] iv = new byte[12];
                random.nextBytes(iv);
                var encoder = java.util.Base64.getEncoder();
                var encrypted = cipher(javax.crypto.Cipher.ENCRYPT_MODE, active, iv, context)
                        .doFinal(JSON.writeValueAsBytes(fields));
                return PREFIX + active + ":" + encoder.encodeToString(iv) + ":" + encoder.encodeToString(encrypted);
            } catch (java.io.IOException | java.security.GeneralSecurityException | RuntimeException failure) {
                throw new IllegalStateException("Cannot protect " + purpose + " row");
            }
        }

        String[] open(Object[] context, String stored) {
            try {
                String[] parts = stored.split(":", 6);
                if (!stored.startsWith(PREFIX) || parts.length != 5 || !keys.containsKey(parts[2])) {
                    throw new IllegalArgumentException();
                }
                var decoder = java.util.Base64.getDecoder();
                byte[] iv = decoder.decode(parts[3]);
                if (iv.length != 12) throw new IllegalArgumentException();
                byte[] plain = cipher(javax.crypto.Cipher.DECRYPT_MODE, parts[2], iv, context)
                        .doFinal(decoder.decode(parts[4]));
                return JSON.readValue(plain, String[].class);
            } catch (java.io.IOException | java.security.GeneralSecurityException | RuntimeException failure) {
                throw new IllegalStateException("Cannot authenticate " + purpose + " row");
            }
        }
    }

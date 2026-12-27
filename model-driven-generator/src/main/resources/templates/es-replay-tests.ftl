    @org.junit.jupiter.api.Nested
    class ${aggregate.name}ReplayChecks {
        private final ${aggregate.name}Id id = new ${aggregate.name}Id(42L);
        private final ${aggregate.name}EventStore store = mock(${aggregate.name}EventStore.class);
        private final ${aggregate.name}EventSourcing fold = mock(${aggregate.name}EventSourcing.class);
        private final com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        private final ${aggregate.name}EventAppender appender = new ${aggregate.name}EventAppender(store, mapper, new ${aggregate.name}EventProtection("plain", ""), mock(${project.packageName}.${module.slug}.application.out.CurrentUser.class));

        private ${aggregate.name}EventSourcedRepository repository() {
            return new ${aggregate.name}EventSourcedRepository(mock(${aggregate.name}EntityRepository.class),
                    appender, new ${aggregate.name}EventCodec(mapper), fold<#if aggregate.guarded!false>, mock(${aggregate.name}Access.class)</#if><#if stateTopic??>, mock(org.springframework.cloud.stream.function.StreamOperations.class), mapper</#if>);
        }

        private ${aggregate.name}EventEntity row(Long sequence, int value) {
            var event = new ${aggregate.name}EventEntity();
            event.setAggregateId("42");
            event.setSequenceNumber(sequence);
            event.setEventType("historical-state");
            event.setPayload("{\"revision\":" + value + "}");
            return event;
        }

        private String randomKey() {
            byte[] key = new byte[32];
            new java.security.SecureRandom().nextBytes(key);
            return java.util.Base64.getEncoder().encodeToString(key);
        }

        private ${aggregate.name}EventProtection protectedStore(java.nio.file.Path directory, String active,
                java.util.Map<String, String> keys) throws java.io.IOException {
            var keyring = directory.resolve("keys.json");
            mapper.writeValue(keyring.toFile(), java.util.Map.of("active", active, "keys", keys));
            return new ${aggregate.name}EventProtection("encrypted", keyring.toString());
        }

        @Test
        void protectsEventsAndSavedStatesAcrossRotation(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
                throws java.io.IOException {
            String first = randomKey();
            var before = protectedStore(dir, "first", java.util.Map.of("first", first));
            var user = mock(${project.packageName}.${module.slug}.application.out.CurrentUser.class);
            when(user.username()).thenReturn("operator");
            var writer = new ${aggregate.name}EventAppender(store, mapper, before, user);
            var rows = new java.util.ArrayList<${aggregate.name}EventEntity>();
            when(store.findByAggregateIdOrderBySequenceNumberAsc("42")).thenReturn(rows);
            when(store.save(any())).thenAnswer(call -> {
                ${aggregate.name}EventEntity saved = call.getArgument(0);
                rows.add(saved);
                return saved;
            });
            writer.append("42", "private-event");
            writer.append("42", "saved", java.util.Map.of("name", "private-state"));
            var after = protectedStore(dir, "second", java.util.Map.of("first", first, "second", randomKey()));
            var reader = new ${aggregate.name}EventAppender(store, mapper, after, user);
            reader.append("42", "latest");
            assertEquals(3, rows.size());
            var history = reader.history("42");
            for (int i = 0; i < rows.size(); i++) {
                var stored = rows.get(i);
                assertTrue(stored.getPayload().startsWith(i == 2 ? "modux:v1:second:" : "modux:v1:first:"));
                assertFalse(stored.getPayload().contains("private-"));
                assertNull(stored.getRecordedBy());
                assertNotSame(stored, history.get(i));
                assertEquals("operator", history.get(i).getRecordedBy());
                assertNull(after.forDisplay(stored).getPayload());
                assertNull(after.forDisplay(stored).getRecordedBy());
            }
            assertEquals("\"private-event\"", history.get(0).getPayload());
            assertEquals("{\"name\":\"private-state\"}", history.get(1).getPayload());
            assertThrows(IllegalStateException.class, () -> before.open(rows.get(2)));
            assertThrows(IllegalStateException.class, () -> appender.history("42"));
            rows.get(0).setPayload(rows.get(1).getPayload());
            assertThrows(IllegalStateException.class, () -> reader.append("42", "untrusted"));
            assertEquals(3, rows.size());
        }

        @Test
        void rejectsMismatchedMetadataPlaintextAndMissingKeys(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
                throws java.io.IOException {
            assertThrows(IllegalStateException.class, () -> new ${aggregate.name}EventProtection("encrypted", ""));
            assertThrows(IllegalStateException.class, () -> new ${aggregate.name}EventProtection("plain", "keys"));
            assertThrows(IllegalStateException.class, () -> new ${aggregate.name}EventProtection("typo", ""));
            var keys = protectedStore(dir, "one", java.util.Map.of("one", randomKey()));
            var plain = row(1L, 10);
            assertThrows(IllegalStateException.class, () -> keys.open(plain));
            var event = keys.protect(plain);
            event.setAggregateId("other");
            assertThrows(IllegalStateException.class, () -> keys.open(event));
            event.setAggregateId("42");
            event.setEventType("new-type");
            assertThrows(IllegalStateException.class, () -> keys.open(event));
            event.setEventType(plain.getEventType());
            event.setSequenceNumber(2L);
            assertThrows(IllegalStateException.class, () -> keys.open(event));
            event.setSequenceNumber(1L);
            event.setRecordedBy("unexpected");
            assertThrows(IllegalStateException.class, () -> keys.open(event));
            event.setRecordedBy(null);
            event.setOccurredAt(java.time.LocalDateTime.now());
            assertThrows(IllegalStateException.class, () -> keys.open(event));
        }

        @Test
        void replaysTheSameOrderedPayloadsAcrossRepositoryInstances() {
            when(store.findByAggregateIdOrderBySequenceNumberAsc("42"))
                    .thenReturn(java.util.List.of(row(1L, 10), row(2L, 20)));
            var rebuilt = new ${aggregate.name}();
            java.util.List<Object> decoded = java.util.List.of(java.util.Map.of("revision", 10), java.util.Map.of("revision", 20));
            when(fold.replay(id, decoded)).thenReturn(rebuilt);
            assertSame(rebuilt, repository().findById(id).orElseThrow());
            assertSame(rebuilt, repository().findById(id).orElseThrow());
            verify(fold, times(2)).replay(id, decoded);
            verify(fold, never()).eventsOf(any());
        }

        @Test
        void recoveryAfterAnUnreadablePayloadStartsAtTheBeginning() {
            var damaged = row(2L, 20);
            damaged.setPayload("{");
            when(store.findByAggregateIdOrderBySequenceNumberAsc("42"))
                    .thenReturn(java.util.List.of(row(1L, 10), damaged))
                    .thenReturn(java.util.List.of(row(1L, 10), row(2L, 20)));
            var first = repository();
            assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class, () -> first.findById(id));
            verifyNoInteractions(fold);
            var rebuilt = new ${aggregate.name}();
            when(fold.replay(id, java.util.List.of(java.util.Map.of("revision", 10), java.util.Map.of("revision", 20))))
                    .thenReturn(rebuilt);
            assertSame(rebuilt, repository().findById(id).orElseThrow());
            verify(store, never()).save(any());
        }

        @Test
        void rejectsBrokenHistoryBeforeFoldingOrAppending() {
            var repository = repository();
            for (Long bad : new Long[]{null, 1L, 3L}) {
                when(store.findByAggregateIdOrderBySequenceNumberAsc("42"))
                        .thenReturn(java.util.List.of(row(1L, 10), row(bad, 20)));
                var error = assertThrows(IllegalStateException.class, () -> repository.findById(id));
                assertTrue(error.getMessage().contains("expected 2, found " + bad));
                assertThrows(IllegalStateException.class, () -> appender.append("42", "next"));
                assertThrows(IllegalStateException.class, () -> appender.append("42", "named", "next"));
            }
            verifyNoInteractions(fold);
            verify(store, never()).save(any());
        }
    }

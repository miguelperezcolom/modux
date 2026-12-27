    @org.junit.jupiter.api.Nested
    class ${aggregate.name}ReplayChecks {
        private final ${aggregate.name}Id id = new ${aggregate.name}Id(42L);
        private final ${aggregate.name}EventStore store = mock(${aggregate.name}EventStore.class);
        private final ${aggregate.name}EventSourcing fold = mock(${aggregate.name}EventSourcing.class);
        private final com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        private final ${aggregate.name}EventAppender appender = new ${aggregate.name}EventAppender(store, mapper, mock(${project.packageName}.${module.slug}.application.out.CurrentUser.class));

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

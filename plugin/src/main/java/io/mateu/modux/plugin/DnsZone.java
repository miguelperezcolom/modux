package io.mateu.modux.plugin;

import java.io.IOException;
import java.util.List;

/**
 * A zone at its provider. It adds and removes one record at a time: there is no way to set what a
 * name has, because the rest of it may belong to somebody else.
 */
public interface DnsZone {

    /** acme.com */
    String name();

    /** Everything at that name, of every type. */
    List<DnsRecord> at(String name) throws IOException, InterruptedException;

    /** Next to whatever there is. */
    void add(DnsRecord record) throws IOException, InterruptedException;

    /** Only that one, as {@link #at} read it. */
    void remove(DnsRecord record) throws IOException, InterruptedException;

    /** Whether it can be removed leaving its neighbours alone. */
    default boolean removable(DnsRecord record, List<DnsRecord> neighbours) {
        return true;
    }
}

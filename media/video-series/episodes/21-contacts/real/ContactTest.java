package com.example.contacts.contacts.domain.aggregates.contact;

import org.junit.jupiter.api.Test;
import com.example.contacts.contacts.domain.aggregates.contact.vo.Type;
import static org.junit.jupiter.api.Assertions.*;

class ContactTest {

    @Test
    void should_instantiate_successfully() {
        var aggregate = new Contact();
        assertNotNull(aggregate);
    }

    @Test
    void accepts_what_keeps_its_rules() {
        assertNotNull(Contact.of("sample", "sample", "someone@example.com", Type.NEIGHBOUR));
    }

    @Test
    void refuses_email_is_not_an_e_mail_address() {
        var refused = assertThrows(com.example.contacts.application.BusinessRuleException.class,
                () -> Contact.of("sample", "sample", "someone@", Type.NEIGHBOUR));
        assertEquals("email: is not an e-mail address", refused.getMessage());
    }

    @Test
    void refuses_a_contact_needs_a_phone_or_an_e_mail() {
        var refused = assertThrows(com.example.contacts.application.BusinessRuleException.class,
                () -> Contact.of("sample", null, null, Type.NEIGHBOUR));
        assertEquals("A contact needs a phone or an e-mail", refused.getMessage());
    }

}

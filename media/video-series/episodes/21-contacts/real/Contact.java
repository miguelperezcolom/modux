package com.example.contacts.contacts.domain.aggregates.contact;

import io.mateu.workflow.ddd.AggregateRoot;
import com.example.contacts.contacts.domain.aggregates.contact.vo.ContactId;
import com.example.contacts.contacts.domain.aggregates.contact.vo.Type;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@AllArgsConstructor
@Getter
public class Contact extends AggregateRoot {


ContactId id;

            String name;
            String phone;
            String email;
        Type type;

public static Contact of(
            String name,
            String phone,
            String email,
        Type type
) {
Contact p = new Contact();
    p.name = name;
    p.phone = phone;
    p.email = email == null || email.isBlank() ? null : email;
    p.type = type;
p.checkInvariants();
return p;
}

public void update(
            String name,
            String phone,
            String email,
        Type type
) {
    this.name = name;
    this.phone = phone;
    this.email = email == null || email.isBlank() ? null : email;
    this.type = type;
checkInvariants();
}

private void checkInvariants() {
    // invariant: email: is not an e-mail address
    if (!(this.email == null || this.email.isBlank() || this.email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) {
        throw com.example.contacts.application.BusinessRuleException.invalid("email: is not an e-mail address");
    }
    // invariant: phone is not empty or email is not empty
    if (!(!(this.phone == null || this.phone.toString().isBlank()) || !(this.email == null || this.email.toString().isBlank()))) {
        throw com.example.contacts.application.BusinessRuleException.invalid("A contact needs a phone or an e-mail");
    }
    // The rest of the business invariants are enforced via the ContactInvariants hook (custom module).
}

}

package com.promptguard.entity;

/**
 * What a user is allowed to do. An enum is a fixed list of choices: the compiler
 * rejects anything not listed here, unlike a free-text String.
 */
public enum Role {
    /** Normal user: can send prompts through the gateway. */
    EMPLOYEE,
    /** Manages one team: budgets and team usage. */
    TEAM_ADMIN,
    /** Reads audit logs and edits policy rules. */
    COMPLIANCE_OFFICER,
    /** Full access. */
    ADMIN
}

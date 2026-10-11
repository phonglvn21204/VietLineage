package com.company.project.module.event.model;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.location.entity.Location;

/** Internal, authorized references for applying a validated candidate. Never an HTTP response. */
public record EventReferences(FamilyMember member, Location location) {
}

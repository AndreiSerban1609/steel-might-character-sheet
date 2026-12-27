package com.steelmight.charactersheet.dto;

import java.util.List;

/** PUT /characters/{id}/gear-proficiencies: weapon/armor ids, replacing the stored list. */
public record GearProficienciesRequest(List<String> itemIds) {}

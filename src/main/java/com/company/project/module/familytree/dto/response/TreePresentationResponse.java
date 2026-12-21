package com.company.project.module.familytree.dto.response;

import com.fasterxml.jackson.databind.JsonNode;

public record TreePresentationResponse(long treeId, long version, JsonNode value) {}

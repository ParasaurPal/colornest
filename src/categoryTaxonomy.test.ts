import { describe, expect, it } from "vitest";
import { categoryTaxonomy } from "./categoryTaxonomy";

describe("shared ColorNest category taxonomy", () => {
  it("contains unique, non-empty category names", () => {
    const names = categoryTaxonomy.map(category => category.name);
    expect(names.length).toBeGreaterThan(10);
    expect(names.every(name => name.trim().length > 0)).toBe(true);
    expect(new Set(names).size).toBe(names.length);
  });

  it("keeps subcategories and topics unique within their parent", () => {
    for (const category of categoryTaxonomy) {
      const subcategoryNames = category.subcategories.map(item => item.name);
      expect(subcategoryNames.every(name => name.trim().length > 0)).toBe(true);
      expect(new Set(subcategoryNames).size).toBe(subcategoryNames.length);
      for (const subcategory of category.subcategories) {
        expect(subcategory.topics.every(topic => topic.trim().length > 0)).toBe(true);
        expect(new Set(subcategory.topics).size).toBe(subcategory.topics.length);
      }
    }
  });

  it("retains the exact category, subcategory, and topic hierarchy", () => {
    const animals = categoryTaxonomy.find(category => category.name === "Animals & Wildlife");
    const mammals = animals?.subcategories.find(item => item.name === "Mammals");
    expect(mammals?.topics).toContain("Foxes");
  });

  it("keeps the User Gallery reserved as the final category", () => {
    expect(categoryTaxonomy[categoryTaxonomy.length - 1]?.name).toBe("User Gallery");
    expect(categoryTaxonomy[categoryTaxonomy.length - 1]?.subcategories.map(item => item.name)).toContain("Colored Copies");
  });
});

/**********
 This project is free software; you can redistribute it and/or modify it under
 the terms of the GNU General Public License as published by the
 Free Software Foundation; either version 3.0 of the License, or (at your
 option) any later version. (See <https://www.gnu.org/licenses/gpl-3.0.html>.)

 This project is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
 more details.

 You should have received a copy of the GNU General Public License
 along with this project; if not, write to the Free Software Foundation, Inc.,
 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301  USA
 **********/
// Copyright (c) 2026-2027 Sergio Exposito.  All rights reserved.              

package com.example.demo.integration.repositories;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.domain.models.brand.Brand;
import com.example.demo.domain.models.brand.BrandType;
import com.example.demo.domain.models.product.Category;
import com.example.demo.domain.models.product.Collection;
import com.example.demo.domain.models.product.Product;
import com.example.demo.domain.models.product.Subcategory;
import com.example.demo.domain.models.product.Unit;
import com.example.demo.domain.models.strain.Strain;
import com.example.demo.domain.repositories.ProductRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * RED (KAN-7 R1-R4): guard reads only the product side via {@code @SQLRestriction}. R1 true when a
 * live product references the brand; R2 false when none does; R3 false when the only referencing
 * product is soft-deleted; R4 true after the brand itself was soft-deleted.
 */
class BrandDeleteGuardRepositoryTests extends RepositoryTest {

  @Autowired private ProductRepository productRepository;

  private Collection createCollection() {
    Collection collection = new Collection();
    collection.setName("Flowers");
    return this.entityManager.persistAndFlush(collection);
  }

  private Category createCategory() {
    Category category = new Category();
    category.setName("Edibles");
    category.setImageUrl("https://example.com/category.png");
    category.setTagIcon("icon");
    category.setTagColor("#000000");
    return this.entityManager.persistAndFlush(category);
  }

  private Subcategory createSubcategory(Category category) {
    Subcategory subcategory = new Subcategory();
    subcategory.setName("Gummies");
    subcategory.setCategory(category);
    subcategory.setImageUrl("https://example.com/subcategory.png");
    subcategory.setTagIcon("icon");
    subcategory.setTagColor("#111111");
    return this.entityManager.persistAndFlush(subcategory);
  }

  private Unit createUnit(String name) {
    Unit unit = new Unit();
    unit.setName(name);
    return this.entityManager.persistAndFlush(unit);
  }

  private Brand createBrand() {
    BrandType brandType = new BrandType();
    brandType.setName("grower");
    BrandType persisted = this.entityManager.persistAndFlush(brandType);
    Brand brand =
        Brand.builder()
            .name("Guard Brand")
            .description("description")
            .email("guard@yopmail.com")
            .stateLicense("LIC-GUARD")
            .brandType(persisted)
            .logoImageUrl("https://example.com/logo.png")
            .adminId(1)
            .enabled(Boolean.TRUE)
            .build();
    return this.entityManager.persistAndFlush(brand);
  }

  private Strain createStrain() {
    Strain strain = new Strain();
    strain.setUcpc("UCPC-GUARD-001-" + System.nanoTime());
    strain.setName("Blue Dream");
    strain.setDescription("A balanced hybrid strain");
    strain.setStrainTypeId(StrainReferenceDataFixtures.seedStrainType(this.entityManager));
    strain.setSeedCompanyId(StrainReferenceDataFixtures.seedSeedCompany(this.entityManager));
    strain.setCalmingEnergizingValue(5);
    return this.entityManager.persistAndFlush(strain);
  }

  private Product createProduct(String ocpc, Brand brand) {
    Category category = createCategory();
    Collection collection = createCollection();
    Subcategory subcategory = createSubcategory(category);
    Strain strain = createStrain();
    Unit formatUnit = createUnit("gram-" + System.nanoTime());
    Unit contentUnit = createUnit("milligram-" + System.nanoTime());
    Product product =
        Product.builder()
            .ocpc(ocpc + "-" + System.nanoTime())
            .title("Guard Gummies")
            .description("desc")
            .collection(collection)
            .category(category)
            .subcategory(subcategory)
            .brand(brand)
            .strain(strain)
            .formatValue(10)
            .formatUnit(formatUnit)
            .contentValue(100)
            .contentUnit(contentUnit)
            .enabled(Boolean.TRUE)
            .build();
    return this.entityManager.persistAndFlush(product);
  }

  @Test
  @DisplayName("R1 returns true when a live product references the brand")
  void should_returnTrue_when_liveProductReferencesBrand() {
    Brand brand = createBrand();
    createProduct("OCPC-GUARD-R1", brand);
    assertTrue(productRepository.existsByBrandId(brand.getId()));
  }

  @Test
  @DisplayName("R2 returns false when no product references the brand")
  void should_returnFalse_when_noProductReferencesBrand() {
    Brand brand = createBrand();
    assertFalse(productRepository.existsByBrandId(brand.getId()));
  }

  @Test
  @DisplayName("R3 returns false when only referencing product is soft-deleted")
  void should_returnFalse_when_onlyReferencingProductIsSoftDeleted() {
    Brand brand = createBrand();
    Product product = createProduct("OCPC-GUARD-R3", brand);
    product.setDeletedAt(LocalDateTime.now());
    this.entityManager.persistAndFlush(product);
    this.entityManager.clear();
    assertFalse(productRepository.existsByBrandId(brand.getId()));
  }

  @Test
  @DisplayName("R4 returns true after brand soft-deleted while live product references it")
  void should_returnTrue_when_brandSoftDeletedButLiveProductReferencesIt() {
    Brand brand = createBrand();
    createProduct("OCPC-GUARD-R4", brand);
    brand.setDeletedAt(LocalDateTime.now());
    this.entityManager.persistAndFlush(brand);
    this.entityManager.clear();
    assertTrue(productRepository.existsByBrandId(brand.getId()));
  }
}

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

package com.example.demo.integration.endpoints;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.demo.domain.models.brand.Brand;
import com.example.demo.domain.models.brand.BrandType;
import com.example.demo.domain.models.product.Category;
import com.example.demo.domain.models.product.Collection;
import com.example.demo.domain.models.product.Product;
import com.example.demo.domain.models.product.Subcategory;
import com.example.demo.domain.models.product.Unit;
import com.example.demo.domain.models.strain.Strain;
import com.example.demo.domain.repositories.BrandRepository;
import com.example.demo.domain.repositories.BrandTypeRepository;
import com.example.demo.domain.repositories.CategoryRepository;
import com.example.demo.domain.repositories.CollectionRepository;
import com.example.demo.domain.repositories.ProductRepository;
import com.example.demo.domain.repositories.StrainRepository;
import com.example.demo.domain.repositories.SubcategoryRepository;
import com.example.demo.domain.repositories.UnitRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Endpoint tests E1-E10 for {@code DELETE /api/brands/{id}} (KAN-7). Teardown deletes products
 * (and dependent rows) BEFORE brands because {@code fk_products_brands} has no ON DELETE CASCADE.
 */
class BrandDeleteEndpointsTests extends EndpointIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private CollectionRepository collectionRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private SubcategoryRepository subcategoryRepository;
  @Autowired private UnitRepository unitRepository;
  @Autowired private BrandTypeRepository brandTypeRepository;
  @Autowired private BrandRepository brandRepository;
  @Autowired private StrainRepository strainRepository;
  @Autowired private ProductRepository productRepository;
  @Autowired private EntityManagerFactory entityManagerFactory;

  private BrandType savedBrandType;
  private Collection savedCollection;
  private Category savedCategory;
  private Subcategory savedSubcategory;
  private Unit savedFormatUnit;
  private Unit savedContentUnit;
  private Integer strainTypeId;
  private Integer seedCompanyId;

  @BeforeEach
  void setUp() {
    Collection collection = new Collection();
    collection.setName("Flowers");
    savedCollection = collectionRepository.save(collection);

    Category category = new Category();
    category.setName("Edibles");
    category.setImageUrl("https://example.com/category.png");
    category.setTagIcon("icon");
    category.setTagColor("#000000");
    savedCategory = categoryRepository.save(category);

    Subcategory subcategory = new Subcategory();
    subcategory.setName("Gummies");
    subcategory.setCategory(savedCategory);
    subcategory.setImageUrl("https://example.com/subcategory.png");
    subcategory.setTagIcon("icon");
    subcategory.setTagColor("#111111");
    savedSubcategory = subcategoryRepository.save(subcategory);

    Unit formatUnit = new Unit();
    formatUnit.setName("gram");
    savedFormatUnit = unitRepository.save(formatUnit);

    Unit contentUnit = new Unit();
    contentUnit.setName("milligram");
    savedContentUnit = unitRepository.save(contentUnit);

    BrandType brandType = new BrandType();
    brandType.setName("grower");
    savedBrandType = brandTypeRepository.save(brandType);

    strainTypeId = seedNative("INSERT INTO strain_types (name) VALUES ('Sativa') RETURNING id");
    seedCompanyId =
        seedNative("INSERT INTO seed_companies (name) VALUES ('Acme Seeds') RETURNING id");
  }

  @AfterEach
  void tearDown() {
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      EntityTransaction tx = entityManager.getTransaction();
      try {
        tx.begin();
        entityManager.createNativeQuery("DELETE FROM products").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM strains").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM seed_companies").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM strain_types").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM brands").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM subcategories").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM categories").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM collections").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM units").executeUpdate();
        tx.commit();
      } catch (Exception e) {
        if (tx.isActive()) {
          tx.rollback();
        }
        throw e;
      }
    }
    brandTypeRepository.deleteAll();
  }

  private Brand seedBrand(String name) {
    Brand brand =
        Brand.builder()
            .name(name)
            .description("description")
            .email(name + "@yopmail.com")
            .stateLicense("LIC-" + name)
            .brandType(savedBrandType)
            .logoImageUrl("https://example.com/logo.png")
            .adminId(1)
            .enabled(Boolean.TRUE)
            .build();
    return brandRepository.save(brand);
  }

  private Strain seedStrain(String ucpc) {
    Strain strain = new Strain();
    strain.setUcpc(ucpc + "-" + System.nanoTime());
    strain.setName("Blue Dream");
    strain.setDescription("A balanced hybrid strain");
    strain.setStrainTypeId(strainTypeId);
    strain.setSeedCompanyId(seedCompanyId);
    strain.setCalmingEnergizingValue(5);
    return strainRepository.save(strain);
  }

  private Product seedProduct(String ocpc, Brand brand, Strain strain) {
    Product product =
        Product.builder()
            .ocpc(ocpc + "-" + System.nanoTime())
            .title("Title " + ocpc)
            .description("desc")
            .collection(savedCollection)
            .category(savedCategory)
            .subcategory(savedSubcategory)
            .brand(brand)
            .strain(strain)
            .formatValue(10)
            .formatUnit(savedFormatUnit)
            .contentValue(100)
            .contentUnit(savedContentUnit)
            .enabled(Boolean.TRUE)
            .build();
    return productRepository.save(product);
  }

  private Integer seedNative(String sql) {
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      EntityTransaction tx = entityManager.getTransaction();
      tx.begin();
      Number result = (Number) entityManager.createNativeQuery(sql).getSingleResult();
      tx.commit();
      return result.intValue();
    }
  }

  private Object[] brandRow(long id) {
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      return (Object[])
          entityManager
              .createNativeQuery(
                  "SELECT id, name, deleted_at, modified_at FROM brands WHERE id = :id")
              .setParameter("id", id)
              .getSingleResult();
    }
  }

  @Test
  @DisplayName("E1 200 retires brand and removes it from list/get/patch reads")
  void should_return200AndHideFromReads_when_liveBrandWithoutLiveProducts() throws Exception {
    Brand brand = seedBrand("retireme");

    mockMvc
        .perform(delete("/api/brands/" + brand.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value(brand.getId()))
        .andExpect(jsonPath("$.data.name").value("retireme"))
        .andExpect(jsonPath("$.data.brandTypeName").value("grower"))
        .andExpect(jsonPath("$.data.adminId").value(1));

    mockMvc.perform(get("/api/brands/" + brand.getId())).andExpect(status().isNotFound());
    mockMvc.perform(get("/api/brands")).andExpect(status().isOk());

    ObjectNode patch = objectMapper.createObjectNode();
    patch.put("name", "new-name");
    mockMvc
        .perform(
            patch("/api/brands/" + brand.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(patch)))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("E2 brands row stays present with deleted_at set and modified_at refreshed")
  void should_keepRowWithDeletedAt_when_retired() throws Exception {
    Brand brand = seedBrand("rowcheck");
    Object before = brandRow(brand.getId())[3];

    mockMvc.perform(delete("/api/brands/" + brand.getId())).andExpect(status().isOk());

    Object[] row = brandRow(brand.getId());
    assertNotNull(row[2]);
    assertNotNull(row[3]);
    assertTrue(before == null || !row[3].equals(before));
  }

  @Test
  @DisplayName("E3 sequential retry after completed retirement returns 404")
  void should_return404_when_retryStartsAfterRetirementCommitted() throws Exception {
    Brand brand = seedBrand("retryme");

    mockMvc.perform(delete("/api/brands/" + brand.getId())).andExpect(status().isOk());

    mockMvc
        .perform(delete("/api/brands/" + brand.getId()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("E4 unknown id returns 404")
  void should_return404_when_brandUnknown() throws Exception {
    mockMvc
        .perform(delete("/api/brands/999999"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.errors[0].field").value("general"));
  }

  @Test
  @DisplayName("E5 live-product reference returns 409 and brand stays readable")
  void should_return409_when_liveProductReferencesBrand() throws Exception {
    Brand brand = seedBrand("usedbrand");
    Strain strain = seedStrain("UCPC-E5");
    seedProduct("OCPC-E5", brand, strain);

    mockMvc
        .perform(delete("/api/brands/" + brand.getId()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409))
        .andExpect(jsonPath("$.errors[0].field").value("general"));

    mockMvc
        .perform(get("/api/brands/" + brand.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("usedbrand"));
  }

  @Test
  @DisplayName("E6 only soft-deleted products do not block retirement")
  void should_return200_when_onlySoftDeletedProductsReferenceBrand() throws Exception {
    Brand brand = seedBrand("withdrawn");
    Strain strain = seedStrain("UCPC-E6");
    Product product = seedProduct("OCPC-E6", brand, strain);
    product.setDeletedAt(LocalDateTime.now());
    productRepository.save(product);

    mockMvc
        .perform(delete("/api/brands/" + brand.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value(brand.getId()));
  }

  @Test
  @DisplayName("E7 non-numeric id returns 400")
  void should_return400_when_idIsNonNumeric() throws Exception {
    mockMvc
        .perform(delete("/api/brands/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.errors[0].field").value("id"));
  }

  @Test
  @DisplayName("E8 missing or retired brand returns 404 even when a live product references it")
  void should_return404_when_retiredBrandHasLiveProduct() throws Exception {
    Brand brand = seedBrand("retiredref");
    Strain strain = seedStrain("UCPC-E8");
    seedProduct("OCPC-E8", brand, strain);
    brand.setDeletedAt(LocalDateTime.now());
    brandRepository.save(brand);

    mockMvc
        .perform(delete("/api/brands/" + brand.getId()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("E9 409 leaves the product unchanged")
  void should_leaveProductUnchanged_when_deleteRefusedWith409() throws Exception {
    Brand brand = seedBrand("unchanged");
    Strain strain = seedStrain("UCPC-E9");
    Product product = seedProduct("OCPC-E9-FIXED", brand, strain);
    Long productId = product.getId();

    mockMvc.perform(delete("/api/brands/" + brand.getId())).andExpect(status().isConflict());

    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      Object[] row =
          (Object[])
              entityManager
                  .createNativeQuery("SELECT id, deleted_at FROM products WHERE id = :id")
                  .setParameter("id", productId)
                  .getSingleResult();
      assertEquals(productId.longValue(), ((Number) row[0]).longValue());
      assertEquals(null, row[1]);
    }
  }

  @Test
  @DisplayName("E10 overflowing id returns 400")
  void should_return400_when_idOverflowsLong() throws Exception {
    mockMvc
        .perform(delete("/api/brands/9223372036854775808"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.errors[0].field").value("id"));
  }
}

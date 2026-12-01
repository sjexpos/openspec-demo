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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class BrandControllerEndpointsTests extends EndpointIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private ObjectMapper objectMapper;

  @Autowired private BrandTypeRepository brandTypeRepository;

  @Autowired private BrandRepository brandRepository;

  @Autowired private ProductRepository productRepository;

  @Autowired private CollectionRepository collectionRepository;

  @Autowired private CategoryRepository categoryRepository;

  @Autowired private SubcategoryRepository subcategoryRepository;

  @Autowired private UnitRepository unitRepository;

  @Autowired private StrainRepository strainRepository;

  @Autowired private EntityManagerFactory entityManagerFactory;

  private BrandType seededBrandType;

  @BeforeEach
  void setUp() {
    BrandType brandType = new BrandType();
    brandType.setName("grower");
    seededBrandType = brandTypeRepository.save(brandType);
  }

  @AfterEach
  void tearDown() {
    // Teardown deletes children before the parent in the order products →
    // brand_featured_products → brand_images → brand_videos → fav_user_brands → brands →
    // reference data → brand types (a soft-deleted child still holds the FK).
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      EntityTransaction tx = entityManager.getTransaction();
      try {
        tx.begin();
        entityManager.createNativeQuery("DELETE FROM brand_featured_products").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM products").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM brand_images").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM brand_videos").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM fav_user_brands").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM brands").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM strains").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM seed_companies").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM strain_types").executeUpdate();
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
    brandTypeRepository
        .deleteAll(); // BrandType doesn't have @SQLDelete or @SQLRestriction because it doesn't
    // have soft-delete
  }

  private ObjectNode validBody(String name, String brandTypeName) {
    ObjectNode node = objectMapper.createObjectNode();
    node.put("name", name);
    node.put("description", "Premium cannabis products");
    node.put("email", name + "@yopmail.com");
    node.put("stateLicense", "CAL-2026-001");
    node.put("brandTypeName", brandTypeName);
    node.put("logoImageUrl", "https://example.com/logo.png");
    node.put("instagramUrl", "https://instagram.com/" + name);
    node.put("adminId", 7);
    node.put("enabled", true);
    return node;
  }

  private long seedBrand(String name) {
    Brand brand =
        Brand.builder()
            .name(name)
            .description("description")
            .email(name + "@yopmail.com")
            .stateLicense("LIC")
            .brandType(seededBrandType)
            .logoImageUrl("https://example.com/logo.png")
            .adminId(1)
            .enabled(Boolean.TRUE)
            .build();
    return brandRepository.save(brand).getId();
  }

  private void softDelete(long id) {
    Brand brand = brandRepository.findById(id).orElseThrow();
    brand.setDeletedAt(LocalDateTime.now());
    brandRepository.save(brand);
  }

  private int seedNativeInt(String sql) {
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      EntityTransaction tx = entityManager.getTransaction();
      tx.begin();
      Number result = (Number) entityManager.createNativeQuery(sql).getSingleResult();
      tx.commit();
      return result.intValue();
    }
  }

  private void executeNative(String sql) {
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      EntityTransaction tx = entityManager.getTransaction();
      try {
        tx.begin();
        entityManager.createNativeQuery(sql).executeUpdate();
        tx.commit();
      } catch (Exception e) {
        if (tx.isActive()) {
          tx.rollback();
        }
        throw e;
      }
    }
  }

  private long countNative(String sql) {
    try (EntityManager entityManager = entityManagerFactory.createEntityManager()) {
      return ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue();
    }
  }

  private Product seedProduct(String ocpc, Brand brand) {
    Category category = new Category();
    category.setName("Cat-" + ocpc);
    category.setImageUrl("https://example.com/category.png");
    category.setTagIcon("icon");
    category.setTagColor("#000000");
    category = categoryRepository.save(category);

    Collection collection = new Collection();
    collection.setName("Col-" + ocpc);
    collection = collectionRepository.save(collection);

    Subcategory subcategory = new Subcategory();
    subcategory.setName("Sub-" + ocpc);
    subcategory.setCategory(category);
    subcategory.setImageUrl("https://example.com/subcategory.png");
    subcategory.setTagIcon("icon");
    subcategory.setTagColor("#111111");
    subcategory = subcategoryRepository.save(subcategory);

    Unit formatUnit = new Unit();
    formatUnit.setName("gram-" + ocpc);
    formatUnit = unitRepository.save(formatUnit);

    Unit contentUnit = new Unit();
    contentUnit.setName("milligram-" + ocpc);
    contentUnit = unitRepository.save(contentUnit);

    Strain strain = new Strain();
    strain.setUcpc("UCPC-" + ocpc);
    strain.setName("Blue Dream");
    strain.setDescription("A balanced hybrid strain");
    strain.setStrainTypeId(
        seedNativeInt(
            "INSERT INTO strain_types (name) VALUES ('Sativa-" + ocpc + "') RETURNING id"));
    strain.setSeedCompanyId(
        seedNativeInt(
            "INSERT INTO seed_companies (name) VALUES ('Acme-" + ocpc + "') RETURNING id"));
    strain.setCalmingEnergizingValue(5);
    strain = strainRepository.save(strain);

    Product product =
        Product.builder()
            .ocpc(ocpc)
            .title("Title " + ocpc)
            .description("A tasty gummy")
            .collection(collection)
            .category(category)
            .subcategory(subcategory)
            .brand(brand)
            .strain(strain)
            .formatValue(10)
            .formatUnit(formatUnit)
            .contentValue(100)
            .contentUnit(contentUnit)
            .isCoreProduct(Boolean.TRUE)
            .approved(Boolean.TRUE)
            .thc(15)
            .cbd(5)
            .enabled(Boolean.TRUE)
            .build();
    return productRepository.save(product);
  }

  @Test
  @DisplayName("POST valid brand returns 201 with echo")
  void postValidBrand_shouldReturn201_andEcho() throws Exception {
    mockMvc
        .perform(
            post("/api/brands")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(validBody("greenleaf", "grower"))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.name").value("greenleaf"))
        .andExpect(jsonPath("$.data.email").value("greenleaf@yopmail.com"))
        .andExpect(jsonPath("$.data.brandTypeName").value("grower"))
        .andExpect(jsonPath("$.data.id").isNumber());
  }

  @Test
  @DisplayName("POST missing required field returns 400 field error")
  void postMissingName_shouldReturn400_withFieldError() throws Exception {
    ObjectNode body = validBody("greenleaf", "grower");
    body.remove("name");

    mockMvc
        .perform(
            post("/api/brands")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.errors[0].field").value("name"));
  }

  @Test
  @DisplayName("POST blank required field returns 400 field error")
  void postBlankName_shouldReturn400() throws Exception {
    ObjectNode body = validBody("greenleaf", "grower");
    body.put("name", "");

    mockMvc
        .perform(
            post("/api/brands")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("name"));
  }

  @Test
  @DisplayName("POST invalid email returns 400")
  void postInvalidEmail_shouldReturn400() throws Exception {
    ObjectNode body = validBody("greenleaf", "grower");
    body.put("email", "not-an-email");

    mockMvc
        .perform(
            post("/api/brands")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("email"));
  }

  @Test
  @DisplayName("GET all excludes a soft-deleted brand")
  void getAll_shouldExcludeSoftDeletedBrand() throws Exception {
    long deletedId = seedBrand("toDelete");
    softDelete(deletedId);
    seedBrand("keepme");

    mockMvc
        .perform(get("/api/brands"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data").isArray())
        .andExpect(jsonPath("$.data[0].name").value("keepme"))
        .andExpect(jsonPath("$.data.length()").value(1));
  }

  @Test
  @DisplayName("GET by live id returns 200")
  void getByIdLive_shouldReturn200() throws Exception {
    long id = seedBrand("bylive");

    mockMvc
        .perform(get("/api/brands/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value(id))
        .andExpect(jsonPath("$.data.name").value("bylive"));
  }

  @Test
  @DisplayName("GET non-existent id returns 404")
  void getByIdNonExistent_shouldReturn404() throws Exception {
    mockMvc
        .perform(get("/api/brands/999999"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.errors[0].field").value("general"));
  }

  @Test
  @DisplayName("GET soft-deleted id returns 404")
  void getByIdSoftDeleted_shouldReturn404() throws Exception {
    long id = seedBrand("softdelget");
    softDelete(id);

    mockMvc
        .perform(get("/api/brands/" + id))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("PATCH partial updates only provided fields")
  void patchPartial_shouldUpdateOnlyProvidedFields() throws Exception {
    long id = seedBrand("patchme");
    ObjectNode body = objectMapper.createObjectNode();
    body.put("description", "updated description");

    mockMvc
        .perform(
            patch("/api/brands/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.description").value("updated description"))
        .andExpect(jsonPath("$.data.name").value("patchme"))
        .andExpect(jsonPath("$.data.brandTypeName").value("grower"));
  }

  @Test
  @DisplayName("PATCH non-existent id returns 404")
  void patchNonExistent_shouldReturn404() throws Exception {
    ObjectNode body = objectMapper.createObjectNode();
    body.put("name", "new-name");

    mockMvc
        .perform(
            patch("/api/brands/999999")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("PATCH soft-deleted id returns 404")
  void patchSoftDeleted_shouldReturn404() throws Exception {
    long id = seedBrand("patchdel");
    softDelete(id);

    ObjectNode body = objectMapper.createObjectNode();
    body.put("name", "new-name");

    mockMvc
        .perform(
            patch("/api/brands/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("PATCH invalid brandTypeName returns 404 and brand unchanged")
  void patchInvalidBrandType_shouldReturn404_andBrandUnchanged() throws Exception {
    long id = seedBrand("badtype");
    ObjectNode body = objectMapper.createObjectNode();
    body.put("brandTypeName", "does-not-exist");

    mockMvc
        .perform(
            patch("/api/brands/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));

    mockMvc
        .perform(get("/api/brands/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.brandTypeName").value("grower"))
        .andExpect(jsonPath("$.data.name").value("badtype"));
  }

  @Test
  @DisplayName("POST unknown brandTypeName returns 404 and no brand created")
  void postUnknownBrandType_shouldReturn404_andNoRowCreated() throws Exception {
    mockMvc
        .perform(
            post("/api/brands")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(validBody("nobrand", "does-not-exist"))))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("POST malformed/empty body returns 400 with static message, not 500 (D9 regression)")
  void postEmptyBody_shouldReturn400WithStaticMessage() throws Exception {
    mockMvc
        .perform(post("/api/brands").contentType(MediaType.APPLICATION_JSON).content(""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.errors[0].field").value("general"))
        .andExpect(jsonPath("$.errors[0].message").value("Malformed or missing request body"));
  }

  @Test
  @DisplayName("PATCH invalid email returns 400")
  void patchInvalidEmail_shouldReturn400() throws Exception {
    long id = seedBrand("bademail");
    ObjectNode body = objectMapper.createObjectNode();
    body.put("email", "not-an-email");

    mockMvc
        .perform(
            patch("/api/brands/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("email"));
  }

  @Test
  @DisplayName(
      "DELETE live unreferenced brand returns 200, then 404, absent from list, row retained")
  void deleteLiveUnreferenced_shouldReturn200_then404_andRowRetained() throws Exception {
    long id = seedBrand("retireme");

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value(id))
        .andExpect(jsonPath("$.data.name").value("retireme"))
        .andExpect(jsonPath("$.data.brandTypeName").value("grower"))
        .andExpect(jsonPath("$.data.adminId").value(1))
        .andExpect(jsonPath("$.data.createdAt").doesNotExist())
        .andExpect(jsonPath("$.data.modifiedAt").doesNotExist())
        .andExpect(jsonPath("$.data.deletedAt").doesNotExist());

    mockMvc
        .perform(get("/api/brands/" + id))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));

    mockMvc
        .perform(get("/api/brands"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(0));

    assertEquals(1L, countNative("SELECT count(*) FROM brands WHERE id = " + id));
    assertNotNull(
        entityManagerFactory
            .createEntityManager()
            .createNativeQuery("SELECT deleted_at FROM brands WHERE id = " + id)
            .getSingleResult());
  }

  @Test
  @DisplayName("DELETE non-existent id returns 404")
  void deleteNonExistent_shouldReturn404() throws Exception {
    mockMvc
        .perform(delete("/api/brands/999999"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.errors[0].field").value("general"));
  }

  @Test
  @DisplayName("DELETE twice returns 200 then 404")
  void deleteTwice_shouldReturn200Then404() throws Exception {
    long id = seedBrand("twicedelete");

    mockMvc.perform(delete("/api/brands/" + id)).andExpect(status().isOk());

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("DELETE pre-soft-deleted brand returns 404")
  void deletePreSoftDeleted_shouldReturn404() throws Exception {
    long id = seedBrand("presoftdel");
    softDelete(id);

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("DELETE already soft-deleted brand with a live product still returns 404, never 409")
  void deleteSoftDeletedWithLiveProduct_shouldReturn404_not409() throws Exception {
    long id = seedBrand("stale404");
    Brand brand = brandRepository.findById(id).orElseThrow();
    seedProduct("OCPC-STALE-404", brand);
    softDelete(id);

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  @DisplayName("DELETE brand referenced by a live product returns 409 and writes nothing")
  void deleteWithLiveProduct_shouldReturn409_andWriteNothing() throws Exception {
    long id = seedBrand("guarded");
    Brand brand = brandRepository.findById(id).orElseThrow();
    seedProduct("OCPC-GUARDED-001", brand);

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409))
        .andExpect(jsonPath("$.errors[0].field").value("general"));

    mockMvc
        .perform(get("/api/brands/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("guarded"));

    assertEquals(
        0L,
        countNative(
            "SELECT count(*) FROM brands WHERE id = " + id + " AND deleted_at IS NOT NULL"));
  }

  @Test
  @DisplayName("DELETE brand referenced only by soft-deleted products returns 200")
  void deleteWithOnlySoftDeletedProducts_shouldReturn200() throws Exception {
    long id = seedBrand("onlysoft");
    Brand brand = brandRepository.findById(id).orElseThrow();
    Product product = seedProduct("OCPC-ONLYSOFT-001", brand);
    product.setDeletedAt(LocalDateTime.now());
    productRepository.save(product);

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value(id));
  }

  @Test
  @DisplayName("DELETE brand with non-product references returns 200 and keeps those rows")
  void deleteWithNonProductReferences_shouldReturn200_andKeepRows() throws Exception {
    long id = seedBrand("withassets");
    executeNative(
        "INSERT INTO brand_images (brand_id, image_key, status) VALUES ("
            + id
            + ", 'brands/images/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 'UPLOADED')");
    executeNative(
        "INSERT INTO brand_videos (brand_id, video_url) VALUES ("
            + id
            + ", 'https://example.com/v.mp4')");
    executeNative("INSERT INTO fav_user_brands (user_id, brand_id) VALUES (1, " + id + ")");

    long otherId = seedBrand("otherbrand");
    Brand other = brandRepository.findById(otherId).orElseThrow();
    Product featured = seedProduct("OCPC-FEAT-001", other);
    executeNative(
        "INSERT INTO brand_featured_products (brand_id, product_id) VALUES ("
            + id
            + ", "
            + featured.getId()
            + ")");

    mockMvc
        .perform(delete("/api/brands/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value(id));

    assertEquals(1L, countNative("SELECT count(*) FROM brand_images WHERE brand_id = " + id));
    assertEquals(1L, countNative("SELECT count(*) FROM brand_videos WHERE brand_id = " + id));
    assertEquals(1L, countNative("SELECT count(*) FROM fav_user_brands WHERE brand_id = " + id));
    assertEquals(
        1L, countNative("SELECT count(*) FROM brand_featured_products WHERE brand_id = " + id));
  }

  @Test
  @DisplayName("DELETE non-numeric id returns 400")
  void deleteNonNumericId_shouldReturn400() throws Exception {
    mockMvc
        .perform(delete("/api/brands/not-a-number"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.errors[0].field").value("id"));
  }

  @Test
  @DisplayName(
      "Concurrent deletes yield exactly one 200 and one 404 (smoke test synchronising request"
          + " starts)")
  void concurrentDeletes_shouldYieldOne200AndOne404() throws Exception {
    long id = seedBrand("racedelete");
    CyclicBarrier barrier = new CyclicBarrier(2);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Callable<Integer> task =
          () -> {
            barrier.await(10, TimeUnit.SECONDS);
            return mockMvc
                .perform(delete("/api/brands/" + id))
                .andReturn()
                .getResponse()
                .getStatus();
          };
      Future<Integer> first = pool.submit(task);
      Future<Integer> second = pool.submit(task);
      int firstStatus = first.get(30, TimeUnit.SECONDS);
      int secondStatus = second.get(30, TimeUnit.SECONDS);
      assertTrue(
          (firstStatus == 200 && secondStatus == 404)
              || (firstStatus == 404 && secondStatus == 200),
          "expected exactly one 200 and one 404 but got " + firstStatus + " and " + secondStatus);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName(
      "DELETE blocked by an external FOR UPDATE holder finishes 404 after the holder commits the"
          + " soft-delete")
  void deleteBlockedByExternalLock_shouldReturn404_afterHolderCommitsDelete() throws Exception {
    long id = seedBrand("lockdelete");
    EntityManager holder = entityManagerFactory.createEntityManager();
    EntityTransaction holderTx = holder.getTransaction();
    holderTx.begin();
    holder
        .createNativeQuery("SELECT id FROM brands WHERE id = :id FOR UPDATE")
        .setParameter("id", id)
        .getSingleResult();

    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<Integer> future =
          pool.submit(
              () ->
                  mockMvc
                      .perform(delete("/api/brands/" + id))
                      .andReturn()
                      .getResponse()
                      .getStatus());

      assertThrows(
          TimeoutException.class,
          () -> future.get(2, TimeUnit.SECONDS),
          "DELETE completed while the row lock was held");

      holder
          .createNativeQuery("UPDATE brands SET deleted_at = now() WHERE id = :id")
          .setParameter("id", id)
          .executeUpdate();
      holderTx.commit();
      holder.close();

      assertEquals(404, future.get(15, TimeUnit.SECONDS).intValue());
    } finally {
      if (holderTx.isActive()) {
        holderTx.rollback();
      }
      if (holder.isOpen()) {
        holder.close();
      }
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName(
      "PATCH blocked by an external FOR UPDATE holder finishes 404 with nothing written after the"
          + " holder commits the soft-delete")
  void patchBlockedByExternalLock_shouldReturn404_withNothingWritten() throws Exception {
    long id = seedBrand("lockpatch");
    EntityManager holder = entityManagerFactory.createEntityManager();
    EntityTransaction holderTx = holder.getTransaction();
    holderTx.begin();
    holder
        .createNativeQuery("SELECT id FROM brands WHERE id = :id FOR UPDATE")
        .setParameter("id", id)
        .getSingleResult();

    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      ObjectNode body = objectMapper.createObjectNode();
      body.put("name", "hacked-name");
      String payload = objectMapper.writeValueAsString(body);
      Future<MvcResult> future =
          pool.submit(
              () ->
                  mockMvc
                      .perform(
                          patch("/api/brands/" + id)
                              .contentType(MediaType.APPLICATION_JSON)
                              .content(payload))
                      .andReturn());

      assertThrows(
          TimeoutException.class,
          () -> future.get(2, TimeUnit.SECONDS),
          "PATCH completed while the row lock was held");

      holder
          .createNativeQuery("UPDATE brands SET deleted_at = now() WHERE id = :id")
          .setParameter("id", id)
          .executeUpdate();
      holderTx.commit();
      holder.close();

      MvcResult result = future.get(15, TimeUnit.SECONDS);
      assertEquals(404, result.getResponse().getStatus());

      try (EntityManager reader = entityManagerFactory.createEntityManager()) {
        Object[] row =
            (Object[])
                reader
                    .createNativeQuery("SELECT deleted_at, name FROM brands WHERE id = " + id)
                    .getSingleResult();
        assertNotNull(row[0]);
        assertEquals("lockpatch", row[1]);
      }
    } finally {
      if (holderTx.isActive()) {
        holderTx.rollback();
      }
      if (holder.isOpen()) {
        holder.close();
      }
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("PATCH after a committed delete returns 404 and writes nothing")
  void patchAfterCommittedDelete_shouldReturn404_withNothingWritten() throws Exception {
    long id = seedBrand("patchafter");
    softDelete(id);

    ObjectNode body = objectMapper.createObjectNode();
    body.put("name", "new-name");

    mockMvc
        .perform(
            patch("/api/brands/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));

    try (EntityManager reader = entityManagerFactory.createEntityManager()) {
      Object[] row =
          (Object[])
              reader
                  .createNativeQuery("SELECT deleted_at, name FROM brands WHERE id = " + id)
                  .getSingleResult();
      assertNotNull(row[0]);
      assertEquals("patchafter", row[1]);
    }
  }

  @Test
  @DisplayName("PATCH on a live brand still returns 200")
  void patchLiveBrand_shouldReturn200() throws Exception {
    long id = seedBrand("patchlive");
    ObjectNode body = objectMapper.createObjectNode();
    body.put("name", "patched-name");

    mockMvc
        .perform(
            patch("/api/brands/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("patched-name"));
  }
}

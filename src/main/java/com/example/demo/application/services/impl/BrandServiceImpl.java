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

package com.example.demo.application.services.impl;

import com.example.demo.application.exceptions.ConflictException;
import com.example.demo.application.exceptions.NotFoundException;
import com.example.demo.application.services.BrandService;
import com.example.demo.domain.models.brand.Brand;
import com.example.demo.domain.models.brand.BrandType;
import com.example.demo.domain.repositories.BrandRepository;
import com.example.demo.domain.repositories.BrandTypeRepository;
import com.example.demo.domain.repositories.ProductRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service for brand management.
 *
 * <p>Every write path (update and delete) resolves the brand through the shared exclusive locking
 * read {@code BrandRepository.findByIdForUpdate}, so a write overlapping a committed soft-delete
 * observes no row and resolves to {@code 404 Not Found} instead of resurrecting the brand. No
 * write path ever clears {@code deletedAt}: the column transitions from unset to a timestamp only.
 */
@Slf4j
@Service
public class BrandServiceImpl implements BrandService {

  private final BrandRepository brandRepository;
  private final BrandTypeRepository brandTypeRepository;
  private final ProductRepository productRepository;

  public BrandServiceImpl(
      BrandRepository brandRepository,
      BrandTypeRepository brandTypeRepository,
      ProductRepository productRepository) {
    this.brandRepository = brandRepository;
    this.brandTypeRepository = brandTypeRepository;
    this.productRepository = productRepository;
  }

  @Override
  public Iterable<Brand> findAll() {
    return this.brandRepository.findAll();
  }

  @Override
  @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
  public Brand create(
      String name,
      String description,
      String email,
      String stateLicense,
      String brandTypeName,
      String logoImageUrl,
      String instagramUrl,
      String twitterUrl,
      String facebookUrl,
      String websiteUrl,
      Integer adminId,
      Boolean enabled) {
    BrandType brandType =
        this.brandTypeRepository
            .findByName(brandTypeName)
            .orElseThrow(() -> new NotFoundException("Invalid brand type: " + brandTypeName));
    var brand = new Brand();
    brand.setName(name);
    brand.setDescription(description);
    brand.setEmail(email);
    brand.setStateLicense(stateLicense);
    brand.setBrandType(brandType);
    brand.setLogoImageUrl(logoImageUrl);
    brand.setInstagramUrl(instagramUrl);
    brand.setTwitterUrl(twitterUrl);
    brand.setFacebookUrl(facebookUrl);
    brand.setWebsiteUrl(websiteUrl);
    brand.setAdminId(adminId);
    brand.setEnabled(enabled);
    return this.brandRepository.save(brand);
  }

  @Override
  public Optional<Brand> getById(Long id) {
    return this.brandRepository.findById(id);
  }

  @Override
  @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
  public Brand update(
      Long id,
      String name,
      String description,
      String email,
      String stateLicense,
      String brandTypeName,
      String logoImageUrl,
      String instagramUrl,
      String twitterUrl,
      String facebookUrl,
      String websiteUrl,
      Integer adminId,
      Boolean enabled)
      throws NotFoundException {
    Brand brand =
        this.brandRepository
            .findByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Brand not found with ID: " + id));
    if (brandTypeName != null) {
      BrandType brandType =
          this.brandTypeRepository
              .findByName(brandTypeName)
              .orElseThrow(() -> new NotFoundException("Invalid brand type: " + brandTypeName));
      brand.setBrandType(brandType);
    }
    if (name != null) {
      brand.setName(name);
    }
    if (description != null) {
      brand.setDescription(description);
    }
    if (email != null) {
      brand.setEmail(email);
    }
    if (stateLicense != null) {
      brand.setStateLicense(stateLicense);
    }
    if (logoImageUrl != null) {
      brand.setLogoImageUrl(logoImageUrl);
    }
    if (instagramUrl != null) {
      brand.setInstagramUrl(instagramUrl);
    }
    if (twitterUrl != null) {
      brand.setTwitterUrl(twitterUrl);
    }
    if (facebookUrl != null) {
      brand.setFacebookUrl(facebookUrl);
    }
    if (websiteUrl != null) {
      brand.setWebsiteUrl(websiteUrl);
    }
    if (adminId != null) {
      brand.setAdminId(adminId);
    }
    if (enabled != null) {
      brand.setEnabled(enabled);
    }
    return this.brandRepository.save(brand);
  }

  /**
   * Soft-deletes a live brand that is not referenced by any live product.
   *
   * <p>Evaluation order, each step failing fast: (1) exclusive locking read via {@code
   * findByIdForUpdate} — empty resolves to {@code 404 Not Found}, which always wins over the
   * guard; (2) referential guard via {@code ProductRepository.existsByBrandId} — a live
   * reference resolves to {@code 409 Conflict} and writes nothing (the {@code 409} rationale: a
   * well-formed request the catalog state forbids, not malformed input); (3) stamp {@code
   * deletedAt} and save. The row is never physically removed, {@code deletedBy} stays unset,
   * and no product or child row is touched. The {@code deletedAt} column is never cleared by
   * any write path.
   *
   * @param id the brand identifier
   * @return the soft-deleted brand
   * @throws NotFoundException when no live brand exists for the identifier
   * @throws ConflictException when at least one live product references the brand
   */
  @Override
  @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
  public Brand deleteById(Long id) throws NotFoundException, ConflictException {
    Brand brand =
        this.brandRepository
            .findByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Brand not found with ID: " + id));
    if (this.productRepository.existsByBrandId(id)) {
      log.warn("Brand delete rejected by live-product guard for brand ID: {}", id);
      throw new ConflictException(
          "Brand with ID: " + id + " cannot be deleted because it is used by products");
    }
    brand.setDeletedAt(LocalDateTime.now());
    Brand deleted = this.brandRepository.save(brand);
    log.info("Brand soft-deleted with ID: {}", id);
    return deleted;
  }
}

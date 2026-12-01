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

package com.example.demo.application.services;

import com.example.demo.application.exceptions.ConflictException;
import com.example.demo.application.exceptions.NotFoundException;
import com.example.demo.domain.models.brand.Brand;
import java.util.Optional;

public interface BrandService {

  Iterable<Brand> findAll();

  Brand create(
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
      Boolean enabled);

  Optional<Brand> getById(Long id);

  Brand update(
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
      throws NotFoundException;

  /**
   * Soft-deletes a live brand.
   *
   * <p>Evaluation order: exclusive locking read ({@code findByIdForUpdate}) first — empty
   * resolves to {@code 404 Not Found}; then the live-product guard ({@code existsByBrandId}) —
   * a live reference resolves to {@code 409 Conflict} with nothing written; otherwise the
   * brand is stamped with the deletion timestamp and saved.
   *
   * @param id the brand identifier
   * @return the soft-deleted brand
   * @throws NotFoundException when no live brand exists for the identifier
   * @throws ConflictException when at least one live product references the brand
   */
  Brand deleteById(Long id) throws NotFoundException, ConflictException;
}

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
   * Retires a brand by soft delete.
   *
   * @param id brand identifier
   * @return the retired brand
   * @throws NotFoundException when no brand exists with the id or it was already retired
   * @throws ConflictException when a live product still references the brand
   * @implNote Overlapping duplicate DELETEs are not arbitrated: two requests that each resolve
   *     the brand before either retirement commits may both return 200. Only a retry whose
   *     resolution begins after a previous retirement committed is guaranteed 404.
   */
  Brand deleteById(Long id) throws NotFoundException, ConflictException;
}

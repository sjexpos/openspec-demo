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

package com.example.demo.domain.repositories;

import com.example.demo.domain.models.product.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

  // Derived query relying on Product's @SQLRestriction("deleted_at IS NULL") (D7): answers
  // "is this OCPC used by a live product?" without repeating the predicate explicitly.
  boolean existsByOcpc(String ocpc);

  // KAN-7 guard (D-5, NFR-4c): first-match existence check over live products only, relying on
  // Product's @SQLRestriction instead of duplicating the predicate. Never a count query.
  boolean existsByBrandId(Long brandId);
}

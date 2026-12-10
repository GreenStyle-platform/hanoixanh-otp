package org.opentripplanner.osm.tagmapping;

import static org.opentripplanner.osm.wayproperty.MixinPropertiesBuilder.ofWalkSafety;
import static org.opentripplanner.osm.wayproperty.WayPropertiesBuilder.withModes;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;
import static org.opentripplanner.street.model.StreetTraversalPermission.CAR;
import static org.opentripplanner.street.model.StreetTraversalPermission.NONE;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE;

import org.opentripplanner.osm.wayproperty.MixinPropertiesBuilder;
import org.opentripplanner.osm.wayproperty.WayPropertySet;
import org.opentripplanner.osm.wayproperty.specifier.LogicalOrSpecifier;
import org.opentripplanner.osm.wayproperty.specifier.NarrowRoadWidthSpecifier;

/**
 * [Hanoi Phase 1] Bộ ánh xạ thuộc tính OSM tùy biến cho mạng lưới đường bộ TP. Hà Nội:
 * <ul>
 *   <li>Chặn ô tô đi vào ngõ hẹp ({@code service=alley}, {@code living_street}, đường dân sinh
 *   có {@code width < 2.7m} hoặc {@code maxwidth < 2.3m}) nhưng vẫn giữ quyền đi bộ và xe 2 bánh.</li>
 *   <li>Hiệu chỉnh tốc độ cơ giới theo thực tế lưu thông nội đô Hà Nội.</li>
 *   <li>Ưu tiên cầu vượt/hầm bộ hành và vạch sang đường, đồng thời phạt đi bộ dọc lòng đường
 *   các trục hướng tâm thiếu vỉa hè.</li>
 * </ul>
 */
class HanoiMapper extends OsmTagMapper {

  /**
   * Xây dựng tập {@link WayPropertySet} cho Hà Nội; các quy tắc riêng của Hà Nội được khai báo
   * trước khi gọi {@code super.buildWayPropertySet()} để ưu tiên thắng khi đồng điểm khớp.
   */
  @Override
  public WayPropertySet buildWayPropertySet() {
    var props = WayPropertySet.of();

    // Làn dành riêng cho xe buýt nhanh (ví dụ hành lang BRT 01): chặn toàn bộ phương tiện cá nhân.
    props.setProperties("highway=busway", withModes(NONE));

    // Ngõ ngách Hà Nội (service=alley, living_street): chỉ cho đi bộ & xe đạp/2 bánh, chặn CAR
    // (trừ trường hợp trên OSM có tag motorcar=yes sẽ được OsmEntity.overridePermissions bật lại).
    props.setProperties(
      "highway=service;service=alley",
      withModes(PEDESTRIAN_AND_BICYCLE).walkSafety(1.15).bicycleSafety(1.0)
    );
    props.setProperties(
      "highway=living_street",
      withModes(PEDESTRIAN_AND_BICYCLE).walkSafety(1.1).bicycleSafety(0.9)
    );

    // Gỡ quyền CAR với mọi đường dân sinh có mặt cắt width < 2.7m hoặc maxwidth < 2.3m.
    props.setMixinProperties(
      new NarrowRoadWidthSpecifier(2.7, 2.3),
      new MixinPropertiesBuilder().removePermission(CAR)
    );

    // Ưu đãi mạnh (walkSafety < 1.0) cho cầu vượt bộ hành, hầm đi bộ và vạch sang đường chuẩn.
    props.setProperties(
      "highway=footway;bridge=*",
      withModes(PEDESTRIAN).walkSafety(0.85).bicycleSafety(1.1)
    );
    props.setProperties(
      "highway=footway;tunnel=*",
      withModes(PEDESTRIAN).walkSafety(0.85).bicycleSafety(1.1)
    );
    props.setProperties(
      "highway=pedestrian;bridge=*",
      withModes(PEDESTRIAN).walkSafety(0.85).bicycleSafety(0.9)
    );
    props.setProperties(
      "highway=pedestrian;tunnel=*",
      withModes(PEDESTRIAN).walkSafety(0.85).bicycleSafety(0.9)
    );
    props.setProperties(
      "highway=footway;footway=crossing",
      withModes(PEDESTRIAN).walkSafety(0.9).bicycleSafety(1.1)
    );

    // Các trục đại lộ lớn (trunk, primary): phạt đi bộ dưới lòng đường ở mức cao.
    props.setProperties("highway=trunk", withModes(ALL).walkSafety(9.5).bicycleSafety(7.5));
    props.setProperties("highway=trunk_link", withModes(ALL).walkSafety(9.5).bicycleSafety(2.2));
    props.setProperties("highway=primary", withModes(ALL).walkSafety(2.8).bicycleSafety(2.1));
    props.setProperties("highway=primary_link", withModes(ALL).walkSafety(2.8).bicycleSafety(2.1));

    // Nếu đường primary thiếu vỉa hè tường minh (sidewalk=no), nhân thêm 1.25 (2.8 * 1.25 = 3.5).
    props.setMixinProperties(
      new LogicalOrSpecifier(
        "highway=primary;sidewalk=no",
        "highway=primary_link;sidewalk=no"
      ),
      ofWalkSafety(1.25)
    );

    /*
     * Bảng tốc độ ô tô thực tế nội đô Hà Nội (đơn vị m/s):
     * motorway ~80 km/h (22.2), trunk ~40 km/h (11.1), primary ~28 km/h (7.8),
     * secondary ~24 km/h (6.7), tertiary ~20 km/h (5.5), unclassified ~17 km/h (4.7),
     * residential ~15 km/h (4.2), service ~13 km/h (3.6), living_street ~10 km/h (2.8),
     * maxPossible ~100 km/h (27.8), default ~20 km/h (5.5).
     */
    props.setMaxPossibleCarSpeed(27.8f);
    props.setDefaultCarSpeed(5.5f);
    props.setCarSpeed("highway=motorway", 22.2f);
    props.setCarSpeed("highway=motorway_link", 12.5f);
    props.setCarSpeed("highway=trunk", 11.1f);
    props.setCarSpeed("highway=trunk_link", 8.3f);
    props.setCarSpeed("highway=primary", 7.8f);
    props.setCarSpeed("highway=primary_link", 6.1f);
    props.setCarSpeed("highway=secondary", 6.7f);
    props.setCarSpeed("highway=secondary_link", 5.5f);
    props.setCarSpeed("highway=tertiary", 5.5f);
    props.setCarSpeed("highway=tertiary_link", 4.7f);
    props.setCarSpeed("highway=unclassified", 4.7f);
    props.setCarSpeed("highway=residential", 4.2f);
    props.setCarSpeed("highway=service", 3.6f);
    props.setCarSpeed("highway=living_street", 2.8f);

    // Kế thừa toàn bộ các quy tắc nền còn lại (motorroad=yes, surface=*, naming, slopeOverride...)
    // từ OsmTagMapper mặc định.
    props.addPickers(super.buildWayPropertySet());
    return props.build();
  }
}

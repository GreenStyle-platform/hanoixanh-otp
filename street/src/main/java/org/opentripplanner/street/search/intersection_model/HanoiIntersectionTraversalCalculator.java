package org.opentripplanner.street.search.intersection_model;

import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.search.TraverseMode;

/**
 * [Hanoi Phase 1] Mô hình tính chi phí qua nút giao dành riêng cho đô thị Hà Nội.
 * <p>
 * Khắc phục "nghịch lý sang đường bộ hành" của {@link SimpleIntersectionTraversalCalculator}:
 * phạt nặng hành vi đi bộ băng ngang hoặc rẽ cắt ngang dòng xe trên các đại lộ nhiều làn
 * không có đèn tín hiệu, vạch sang đường hay cầu vượt/hầm, nhưng vẫn miễn phạt khi đi thẳng
 * dọc theo vỉa hè qua đầu các ngõ nhỏ.
 */
public class HanoiIntersectionTraversalCalculator extends SimpleIntersectionTraversalCalculator {

  /** Ngưỡng tốc độ cơ giới (m/s) phân loại cạnh trục secondary (~23.4 km/h) trở lên. */
  public static final float ARTERIAL_SECONDARY_SPEED_MPS = 6.5f;
  /** Ngưỡng tốc độ cơ giới (m/s) phân loại cạnh trục primary (~27 km/h) trở lên. */
  public static final float ARTERIAL_PRIMARY_SPEED_MPS = 7.5f;
  /** Ngưỡng tốc độ cơ giới (m/s) phân loại cạnh trục trunk/cao tốc đô thị (~38 km/h) trở lên. */
  public static final float ARTERIAL_TRUNK_SPEED_MPS = 10.5f;

  /** Góc lệch tối đa (độ) coi là đi thẳng dọc vỉa hè đại lộ qua ngã ba ngõ nhỏ. */
  public static final int STRAIGHT_CONTINUATION_MAX_ANGLE_DEG = 25;
  /** Góc lệch trục tối thiểu (độ) để coi trục cơ giới tại nút giao cắt ngang hướng đi bộ. */
  public static final int TRANSVERSE_CROSSING_MIN_AXIS_DIFF_DEG = 35;

  /** Thời gian phạt an toàn (giây) khi băng thẳng qua trục trunk không đèn/crossing. */
  public static final double DIRECT_CROSSING_TRUNK_PENALTY_SEC = 210.0;
  /** Thời gian phạt an toàn (giây) khi băng thẳng qua trục primary không đèn/crossing. */
  public static final double DIRECT_CROSSING_PRIMARY_PENALTY_SEC = 165.0;
  /** Thời gian phạt an toàn (giây) khi băng thẳng qua trục secondary không đèn/crossing. */
  public static final double DIRECT_CROSSING_SECONDARY_PENALTY_SEC = 120.0;

  /** Thời gian phạt an toàn (giây) khi rẽ cắt ngang dòng xe trên trục trunk. */
  public static final double ACROSS_TRAFFIC_TRUNK_PENALTY_SEC = 150.0;
  /** Thời gian phạt an toàn (giây) khi rẽ cắt ngang dòng xe trên trục primary. */
  public static final double ACROSS_TRAFFIC_PRIMARY_PENALTY_SEC = 110.0;
  /** Thời gian phạt an toàn (giây) khi rẽ cắt ngang dòng xe trên trục secondary. */
  public static final double ACROSS_TRAFFIC_SECONDARY_PENALTY_SEC = 60.0;

  /** Khởi tạo bộ tính nút giao Hà Nội với hướng lái xe theo cấu hình (mặc định bên phải). */
  public HanoiIntersectionTraversalCalculator(DrivingDirection drivingDirection) {
    super(drivingDirection);
  }

  /**
   * Tính thời gian (tương đương chi phí an toàn) cho người đi bộ đi qua nút giao {@code v}
   * từ cạnh {@code from} sang cạnh {@code to}.
   */
  @Override
  protected double computeWalkingTraversalDuration(
    IntersectionVertex v,
    StreetEdge from,
    StreetEdge to,
    float toSpeed
  ) {
    final double baseDuration = computeNonDrivingTraversalDuration(from, to, toSpeed);

    // Nút giao có đèn tín hiệu đi bộ -> chỉ cộng thời gian chờ đèn chuẩn (15s).
    if (v.hasWalkingTrafficLight()) {
      return baseDuration + getExpectedWalkingAndCyclingTrafficLightTimeSec();
    }

    // Đang đi qua vạch sang đường hoặc kết nối lên cầu vượt/hầm/ga -> an toàn, không phạt.
    if (isSafePedestrianInfrastructure(from, to)) {
      return baseDuration;
    }

    // Kiểm tra xem tại nút giao v có trục cơ giới lớn đi qua hay không; đường nội bộ nhỏ thì bỏ qua.
    float maxArterialSpeed = findMaxArterialCarSpeed(v);
    if (maxArterialSpeed < ARTERIAL_SECONDARY_SPEED_MPS) {
      return baseDuration;
    }

    boolean fromArterial = isArterial(from);
    boolean toArterial = isArterial(to);
    int turnAngle = calculateTurnAngle(from, to);

    // Chống phạt nhầm: đi thẳng dọc vỉa hè đại lộ qua đầu ngõ nhỏ (góc rẽ < 25 độ) không bị phạt.
    if (fromArterial && toArterial && Math.abs(turnAngle) < STRAIGHT_CONTINUATION_MAX_ANGLE_DEG) {
      return baseDuration;
    }

    // Trường hợp 1: Đi trên các cạnh phi cơ giới (!fromArterial && !toArterial) tại nút giao có đại lộ.
    // Chỉ phạt nếu có ít nhất một trục đại lộ cắt ngang (>= 35 độ) hướng di chuyển;
    // nếu đi dọc vỉa hè (footway -> footway) song song trục đại lộ thì giữ nguyên baseDuration.
    if (!fromArterial && !toArterial) {
      float transverseSpeed =
        Math.abs(turnAngle) < STRAIGHT_CONTINUATION_MAX_ANGLE_DEG
          ? findMaxTransverseArterialSpeed(v, from.getOutAngle())
          : Math.max(
              findMaxTransverseArterialSpeed(v, from.getOutAngle()),
              findMaxTransverseArterialSpeed(v, to.getInAngle())
            );
      if (transverseSpeed >= ARTERIAL_SECONDARY_SPEED_MPS) {
        return baseDuration + directCrossingPenalty(transverseSpeed);
      }
      return baseDuration;
    }

    // Trường hợp 2: Từ ngõ rẽ trái cắt ngang dòng xe đại lộ (hoặc ngược lại).
    // Nếu rẽ phải bám vỉa hè cùng bên (isSafeTurn) thì đi tiếp xuống return baseDuration.
    if (isTurnAcrossTraffic(turnAngle)) {
      return baseDuration + acrossTrafficTurnPenalty(maxArterialSpeed);
    }

    return baseDuration;
  }

  /**
   * Kiểm tra nút chuyển tiếp có gắn với hạ tầng sang đường hợp chuẩn (vạch qua đường
   * hoặc bậc thang cầu vượt/hầm/nhà ga) hay không.
   */
  private static boolean isSafePedestrianInfrastructure(StreetEdge from, StreetEdge to) {
    return (
      from.isCrossing() ||
      to.isCrossing() ||
      from.isTransitOrFootbridgeStairs() ||
      to.isTransitOrFootbridgeStairs()
    );
  }

  /** Xác định cạnh có thuộc trục đường cơ giới lớn (cho phép ô tô và tốc độ >= secondary). */
  private static boolean isArterial(StreetEdge edge) {
    return (
      edge.getPermission().allows(TraverseMode.CAR) &&
      edge.getCarSpeed() >= ARTERIAL_SECONDARY_SPEED_MPS
    );
  }

  /** Quét toàn bộ cạnh vào/ra tại nút giao {@code v} để lấy tốc độ cơ giới lớn nhất. */
  private static float findMaxArterialCarSpeed(IntersectionVertex v) {
    float maxSpeed = 0.0f;
    for (Edge edge : v.getIncoming()) {
      if (edge instanceof StreetEdge se && se.getPermission().allows(TraverseMode.CAR)) {
        maxSpeed = Math.max(maxSpeed, se.getCarSpeed());
      }
    }
    for (Edge edge : v.getOutgoing()) {
      if (edge instanceof StreetEdge se && se.getPermission().allows(TraverseMode.CAR)) {
        maxSpeed = Math.max(maxSpeed, se.getCarSpeed());
      }
    }
    return maxSpeed;
  }

  /**
   * Tìm tốc độ trục cơ giới lớn nhất cắt ngang (lệch trục >= 35 độ) so với hướng {@code pathAngle}
   * để phân biệt đi dọc vỉa hè song song đại lộ với việc băng ngang qua lòng đường.
   */
  private static float findMaxTransverseArterialSpeed(IntersectionVertex v, int pathAngle) {
    float maxSpeed = 0.0f;
    for (Edge edge : v.getIncoming()) {
      if (
        edge instanceof StreetEdge se &&
        se.getPermission().allows(TraverseMode.CAR) &&
        axisDiffDegrees(pathAngle, se.getOutAngle()) >= TRANSVERSE_CROSSING_MIN_AXIS_DIFF_DEG
      ) {
        maxSpeed = Math.max(maxSpeed, se.getCarSpeed());
      }
    }
    for (Edge edge : v.getOutgoing()) {
      if (
        edge instanceof StreetEdge se &&
        se.getPermission().allows(TraverseMode.CAR) &&
        axisDiffDegrees(pathAngle, se.getInAngle()) >= TRANSVERSE_CROSSING_MIN_AXIS_DIFF_DEG
      ) {
        maxSpeed = Math.max(maxSpeed, se.getCarSpeed());
      }
    }
    return maxSpeed;
  }

  /** Tính góc lệch trục không hướng trong khoảng [0, 90] độ giữa hai hướng cạnh. */
  private static int axisDiffDegrees(int angleA, int angleB) {
    int diff = Math.floorMod(angleA - angleB, 180);
    return Math.min(diff, 180 - diff);
  }

  /** Chọn mức phạt băng ngang đại lộ tương ứng cấp tốc độ đường tại nút giao. */
  private static double directCrossingPenalty(float maxArterialSpeed) {
    if (maxArterialSpeed >= ARTERIAL_TRUNK_SPEED_MPS) {
      return DIRECT_CROSSING_TRUNK_PENALTY_SEC;
    }
    if (maxArterialSpeed >= ARTERIAL_PRIMARY_SPEED_MPS) {
      return DIRECT_CROSSING_PRIMARY_PENALTY_SEC;
    }
    return DIRECT_CROSSING_SECONDARY_PENALTY_SEC;
  }

  /** Chọn mức phạt khi rẽ cắt ngang luồng xe ngược chiều trên đại lộ. */
  private static double acrossTrafficTurnPenalty(float maxArterialSpeed) {
    if (maxArterialSpeed >= ARTERIAL_TRUNK_SPEED_MPS) {
      return ACROSS_TRAFFIC_TRUNK_PENALTY_SEC;
    }
    if (maxArterialSpeed >= ARTERIAL_PRIMARY_SPEED_MPS) {
      return ACROSS_TRAFFIC_PRIMARY_PENALTY_SEC;
    }
    return ACROSS_TRAFFIC_SECONDARY_PENALTY_SEC;
  }

  /** Đảm bảo bằng nhau chỉ với đúng lớp HanoiIntersectionTraversalCalculator cùng cấu hình. */
  @Override
  public boolean equals(Object o) {
    if (!(o instanceof HanoiIntersectionTraversalCalculator)) {
      return false;
    }
    return super.equals(o);
  }

  @Override
  public int hashCode() {
    return 31 * super.hashCode() + HanoiIntersectionTraversalCalculator.class.hashCode();
  }
}

package com.vietmate.place.service.impl;

import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.client.PlaceSearchClient;
import com.vietmate.place.client.RouteDetailsClient;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
public class PlaceServiceImpl implements PlaceService {

    private static final Logger log = LoggerFactory.getLogger(PlaceServiceImpl.class);

    static final int MIN_QUERY = 2;
    static final int MAX_QUERY = 100;
    static final String NOT_CONFIGURED = "Chức năng bản đồ chưa được cấu hình (thiếu GEOAPIFY_API_KEY trong .env).";
    static final String UNAVAILABLE = "Không lấy được dữ liệu bản đồ lúc này (Google Maps / Geoapify). Vui lòng thử lại sau.";
    private static final Pattern PLACE_ID = Pattern.compile("[A-Za-z0-9_.:-]{6,500}");

    private final PlaceSearchClient searchClient;
    private final RouteDetailsClient routeClient;
    private final MapsProperties properties;

    public PlaceServiceImpl(PlaceSearchClient searchClient, RouteDetailsClient routeClient, MapsProperties properties) {
        this.searchClient = searchClient;
        this.routeClient = routeClient;
        this.properties = properties;
    }

    @Override
    public boolean available() {
        return properties.configured();
    }

    @Override
    public List<PlaceSummary> search(PlaceSearchForm form) {
        if (form == null || !form.hasQuery()) {
            throw new PlaceRuleException("Vui lòng nhập tên địa điểm hoặc từ khóa cần tìm.");
        }
        if (form.q().length() < MIN_QUERY || form.q().length() > MAX_QUERY) {
            throw new PlaceRuleException("Từ khóa phải dài từ " + MIN_QUERY + " đến " + MAX_QUERY + " ký tự.");
        }
        if (form.type() != null && !PlaceSearchForm.TYPES.contains(form.type())) {
            throw new PlaceRuleException("Loại địa điểm không hợp lệ.");
        }
        if (form.minRating() != null && (form.minRating() < 0 || form.minRating() > 5)) {
            throw new PlaceRuleException("Điểm đánh giá tối thiểu phải từ 0 đến 5.");
        }
        if (form.near() != null) {
            checkPoint(form.near());
        }
        return call(() -> searchClient.search(form), "search '" + form.q() + "'");
    }

    @Override
    public Optional<PlaceDetail> details(String placeId) {
        if (placeId == null || !PLACE_ID.matcher(placeId).matches()) {
            throw new PlaceRuleException("Mã địa điểm không hợp lệ.");
        }
        return call(() -> searchClient.details(placeId), "details " + placeId);
    }

    @Override
    public Optional<RouteInfo> route(LatLng from, LatLng to, TravelMode mode) {
        if (from == null || to == null) {
            throw new PlaceRuleException("Vui lòng chọn điểm đi và điểm đến.");
        }
        checkPoint(from);
        checkPoint(to);
        if (from.equals(to)) {
            throw new PlaceRuleException("Điểm đi và điểm đến phải khác nhau.");
        }
        TravelMode m = mode == null ? TravelMode.DRIVE : mode;
        return call(() -> routeClient.route(from, to, m), "route " + m);
    }

    @Override
    public List<RouteMatrixElement> routeMatrix(List<LatLng> waypoints, TravelMode mode) {
        if (waypoints == null || waypoints.size() < 2) {
            throw new PlaceRuleException("Cần ít nhất 2 điểm dừng để tính ma trận lộ trình.");
        }
        for (LatLng p : waypoints) {
            if (p == null) {
                throw new PlaceRuleException("Tọa độ không hợp lệ.");
            }
            checkPoint(p);
        }
        TravelMode m = mode == null ? TravelMode.DRIVE : mode;
        return call(() -> routeClient.computeRouteMatrix(waypoints, m), "routeMatrix " + m);
    }

    private static void checkPoint(LatLng p) {
        if (p.latitude() < -90 || p.latitude() > 90 || p.longitude() < -180 || p.longitude() > 180) {
            throw new PlaceRuleException("Tọa độ không hợp lệ.");
        }
    }

    /** Calls the map provider and turns any failure into a message for the user (the cause is logged). */
    private <T> T call(Supplier<T> action, String what) {
        if (!properties.configured()) {
            throw new PlaceRuleException(NOT_CONFIGURED);
        }
        try {
            return action.get();
        } catch (MapsApiException e) {
            log.warn("Maps API {} failed: {}", what, e.getMessage());
            throw new PlaceRuleException(UNAVAILABLE);
        }
    }
}

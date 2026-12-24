package com.example.engine.geolocation

import com.example.core.model.LocationPreset

/**
 * Generates hardened document-start and runtime-update JavaScript overriding
 * Geolocation.prototype, navigator.geolocation, and navigator.permissions.query
 * strictly inside Open browser's WebView. Does not modify system Android GPS
 * or network IP geolocation.
 */
object GeolocationOverrideProvider {

    fun buildOverrideScript(preset: LocationPreset): String? {
        if (!preset.isValid()) return null
        val lat = preset.latitude.coerceIn(-90.0, 90.0)
        val lng = preset.longitude.coerceIn(-180.0, 180.0)
        val acc = preset.accuracyMeters.coerceIn(1f, 50_000f)

        return """
            (function() {
              'use strict';
              var targetLat = $lat;
              var targetLng = $lng;
              var targetAcc = $acc;

              function captureGeoCaller() {
                try {
                  var stack = String((new Error()).stack || '');
                  var lines = stack.split('\n');
                  for (var i = 1; i < lines.length; i++) {
                    var ln = lines[i].trim();
                    if (!ln || ln.indexOf('captureGeoCaller') !== -1 || ln.indexOf('overrideGet') !== -1 ||
                        ln.indexOf('overrideWatch') !== -1 || ln.indexOf('overrideClear') !== -1 ||
                        ln.indexOf('overridePermQuery') !== -1 || ln.indexOf('pushGeoTel') !== -1) {
                      continue;
                    }
                    var m = ln.match(/((?:https?:\/\/[^\s)]+|about:blank|<anonymous>)):(\d+):(\d+)/);
                    if (m) {
                      var src = m[1];
                      if (src === '<anonymous>' || src.indexOf('about:blank') === 0) return 'inline:' + m[2];
                      var clean = src.split('?')[0].split('#')[0];
                      var base = clean.substring(clean.lastIndexOf('/') + 1) || 'script';
                      return (base.slice(0, 48) + ':' + m[2]);
                    }
                  }
                } catch (_) {}
                return '';
              }

              function pushGeoTel(sev, target, val, detail, callerHint) {
                try {
                  var caller = (typeof callerHint === 'string') ? callerHint : captureGeoCaller();
                  if (typeof window.__obPushTelemetry === 'function') {
                    window.__obPushTelemetry('LOCATION', sev, target, String(val || ''), String(detail || ''), caller);
                    return;
                  }
                  var fb = window.__obGeoFallbackTel;
                  if (!fb) {
                    fb = [];
                    try { Object.defineProperty(window, '__obGeoFallbackTel', { value: fb, configurable: true, writable: true, enumerable: false }); } catch (_) { window.__obGeoFallbackTel = fb; }
                  }
                  if (fb.length < 120) {
                    fb.push({
                      category: 'LOCATION',
                      severity: sev,
                      frame: (window === window.top) ? 'top' : 'iframe',
                      target: target,
                      value: String(val || '').slice(0, 110),
                      detail: String(detail || '').slice(0, 120),
                      caller: String(caller || '').slice(0, 64),
                      hits: 1
                    });
                  }
                } catch (_) {}
              }

              function fmtGeoOptions(opts) {
                try {
                  if (!opts || typeof opts !== 'object') return 'default options';
                  var parts = [];
                  if ('enableHighAccuracy' in opts) parts.push('highAcc=' + Boolean(opts.enableHighAccuracy));
                  if ('timeout' in opts) parts.push('timeout=' + opts.timeout + 'ms');
                  if ('maximumAge' in opts) parts.push('maxAge=' + opts.maximumAge + 'ms');
                  return parts.length ? parts.join(', ') : 'default options';
                } catch (_) {
                  return 'default options';
                }
              }

              function readCoordsState() {
                var st = window.__openBrowserMockGeoState;
                return {
                  lat: st ? st.lat : targetLat,
                  lng: st ? st.lng : targetLng,
                  acc: st ? st.acc : targetAcc
                };
              }

              function makePosition() {
                var c = readCoordsState();
                var ts = Date.now();
                var coordsObj = {
                  latitude: c.lat,
                  longitude: c.lng,
                  altitude: null,
                  accuracy: c.acc,
                  altitudeAccuracy: null,
                  heading: null,
                  speed: null,
                  toJSON: function() {
                    return {
                      latitude: this.latitude,
                      longitude: this.longitude,
                      altitude: this.altitude,
                      accuracy: this.accuracy,
                      altitudeAccuracy: this.altitudeAccuracy,
                      heading: this.heading,
                      speed: this.speed
                    };
                  }
                };
                return {
                  coords: coordsObj,
                  timestamp: ts,
                  toJSON: function() {
                    return {
                      coords: this.coords.toJSON(),
                      timestamp: this.timestamp
                    };
                  }
                };
              }

              function makeGrantedPermissionStatus() {
                return {
                  name: 'geolocation',
                  state: 'granted',
                  onchange: null,
                  addEventListener: function() {},
                  removeEventListener: function() {},
                  dispatchEvent: function() { return true; }
                };
              }

              window.__openBrowserMockGeoState = {
                enabled: true,
                lat: targetLat,
                lng: targetLng,
                acc: targetAcc
              };
              pushGeoTel('SPOOFED', 'Mock location override', 'enabled=true (accuracy=' + Math.round(targetAcc) + 'm)', 'Coordinates redacted from logs', '');

              if (!window.__openBrowserGeoWatchers) {
                window.__openBrowserGeoWatchers = {};
                window.__openBrowserNextWatchId = 10000;
              }

              // Patch navigator.permissions.query so sites pre-checking permission see 'granted'
              if (navigator.permissions && typeof navigator.permissions.query === 'function') {
                if (!window.__openBrowserOrigPermQuery) {
                  window.__openBrowserOrigPermQuery = navigator.permissions.query.bind(navigator.permissions);
                }
                var overridePermQuery = function(desc) {
                  var st = window.__openBrowserMockGeoState;
                  if (st && st.enabled && desc && desc.name === 'geolocation') {
                    pushGeoTel('SPOOFED', 'permissions.query(geolocation)', 'granted (mock active)', '', captureGeoCaller());
                    return Promise.resolve(makeGrantedPermissionStatus());
                  }
                  if (desc && desc.name === 'geolocation') {
                    var cHint = captureGeoCaller();
                    var p = window.__openBrowserOrigPermQuery(desc);
                    if (p && typeof p.then === 'function') {
                      p.then(function(res) {
                        var stateVal = res && res.state ? res.state : 'unknown';
                        pushGeoTel(stateVal === 'denied' ? 'WARNING' : 'SPOOFED', 'permissions.query(geolocation)', stateVal + ' (native)', '', cHint);
                      }, function() {});
                    }
                    return p;
                  }
                  return window.__openBrowserOrigPermQuery(desc);
                };
                try {
                  var permProto = Object.getPrototypeOf(navigator.permissions);
                  if (permProto && typeof permProto.query === 'function') {
                    if (!window.__openBrowserOrigPermProtoQuery) {
                      window.__openBrowserOrigPermProtoQuery = permProto.query;
                    }
                    Object.defineProperty(permProto, 'query', {
                      value: function(desc) {
                        var st = window.__openBrowserMockGeoState;
                        if (st && st.enabled && desc && desc.name === 'geolocation') {
                          pushGeoTel('SPOOFED', 'permissions.query(geolocation)', 'granted (mock active)', '', captureGeoCaller());
                          return Promise.resolve(makeGrantedPermissionStatus());
                        }
                        if (desc && desc.name === 'geolocation') {
                          var cHint = captureGeoCaller();
                          var p = window.__openBrowserOrigPermProtoQuery.call(this, desc);
                          if (p && typeof p.then === 'function') {
                            p.then(function(res) {
                              var stateVal = res && res.state ? res.state : 'unknown';
                              pushGeoTel(stateVal === 'denied' ? 'WARNING' : 'SPOOFED', 'permissions.query(geolocation)', stateVal + ' (native)', '', cHint);
                            }, function() {});
                          }
                          return p;
                        }
                        return window.__openBrowserOrigPermProtoQuery.call(this, desc);
                      },
                      configurable: true,
                      writable: true
                    });
                  }
                } catch (e) {}
                try {
                  Object.defineProperty(navigator.permissions, 'query', {
                    value: overridePermQuery,
                    configurable: true,
                    writable: true
                  });
                } catch (e) {
                  try { navigator.permissions.query = overridePermQuery; } catch (e2) {}
                }
              }

              var geoObj = navigator.geolocation;
              if (!geoObj) {
                return;
              }
              var geoProto = (typeof Geolocation !== 'undefined' && Geolocation.prototype)
                ? Geolocation.prototype
                : Object.getPrototypeOf(geoObj);

              if (!window.__openBrowserOrigGeo) {
                window.__openBrowserOrigGeo = {
                  getCurrentPosition: geoObj.getCurrentPosition.bind(geoObj),
                  watchPosition: geoObj.watchPosition.bind(geoObj),
                  clearWatch: geoObj.clearWatch.bind(geoObj),
                  protoGet: geoProto ? geoProto.getCurrentPosition : null,
                  protoWatch: geoProto ? geoProto.watchPosition : null,
                  protoClear: geoProto ? geoProto.clearWatch : null
                };
              }

              var overrideGet = function(success, error, options) {
                var st = window.__openBrowserMockGeoState;
                var callerHint = captureGeoCaller();
                var optsStr = fmtGeoOptions(options);
                if (!st || !st.enabled) {
                  pushGeoTel('SPOOFED', 'geolocation.getCurrentPosition', 'mock=OFF (native)', optsStr, callerHint);
                  var wrappedOk = function(pos) {
                    var acc = (pos && pos.coords && typeof pos.coords.accuracy === 'number') ? (Math.round(pos.coords.accuracy) + 'm') : 'unknown';
                    pushGeoTel('SPOOFED', 'getCurrentPosition result', 'native fix (accuracy=' + acc + ')', 'Coordinates redacted', callerHint);
                    if (typeof success === 'function') success(pos);
                  };
                  var wrappedErr = function(err) {
                    var code = (err && typeof err.code === 'number') ? err.code : '?';
                    pushGeoTel('WARNING', 'getCurrentPosition error', 'code=' + code + ' (native)', err && err.message ? String(err.message).slice(0, 80) : '', callerHint);
                    if (typeof error === 'function') error(err);
                  };
                  if (window.__openBrowserOrigGeo.protoGet && this) {
                    return window.__openBrowserOrigGeo.protoGet.call(this, wrappedOk, wrappedErr, options);
                  }
                  return window.__openBrowserOrigGeo.getCurrentPosition(wrappedOk, wrappedErr, options);
                }
                pushGeoTel('SPOOFED', 'geolocation.getCurrentPosition', 'mock=ON (accuracy=' + Math.round(st.acc) + 'm)', optsStr, callerHint);
                if (typeof success === 'function') {
                  var pos = makePosition();
                  setTimeout(function() {
                    pushGeoTel('SPOOFED', 'getCurrentPosition result', 'mock delivered (accuracy=' + Math.round(st.acc) + 'm)', 'Coordinates redacted', callerHint);
                    try { success(pos); } catch (e) {}
                  }, 10);
                }
              };

              var overrideWatch = function(success, error, options) {
                var st = window.__openBrowserMockGeoState;
                var callerHint = captureGeoCaller();
                var optsStr = fmtGeoOptions(options);
                if (!st || !st.enabled) {
                  pushGeoTel('SPOOFED', 'geolocation.watchPosition', 'mock=OFF (native)', optsStr, callerHint);
                  var wrappedOk = function(pos) {
                    var acc = (pos && pos.coords && typeof pos.coords.accuracy === 'number') ? (Math.round(pos.coords.accuracy) + 'm') : 'unknown';
                    pushGeoTel('SPOOFED', 'watchPosition update', 'native fix (accuracy=' + acc + ')', 'Coordinates redacted', callerHint);
                    if (typeof success === 'function') success(pos);
                  };
                  var wrappedErr = function(err) {
                    var code = (err && typeof err.code === 'number') ? err.code : '?';
                    pushGeoTel('WARNING', 'watchPosition error', 'code=' + code + ' (native)', err && err.message ? String(err.message).slice(0, 80) : '', callerHint);
                    if (typeof error === 'function') error(err);
                  };
                  if (window.__openBrowserOrigGeo.protoWatch && this) {
                    return window.__openBrowserOrigGeo.protoWatch.call(this, wrappedOk, wrappedErr, options);
                  }
                  return window.__openBrowserOrigGeo.watchPosition(wrappedOk, wrappedErr, options);
                }
                var id = ++window.__openBrowserNextWatchId;
                pushGeoTel('SPOOFED', 'geolocation.watchPosition', 'mock=ON (id=' + id + ', accuracy=' + Math.round(st.acc) + 'm)', optsStr, callerHint);
                var entry = {
                  success: success,
                  timer: null
                };
                if (typeof success === 'function') {
                  entry.timer = setTimeout(function() {
                    var current = window.__openBrowserGeoWatchers[id];
                    if (current && window.__openBrowserMockGeoState && window.__openBrowserMockGeoState.enabled) {
                      pushGeoTel('SPOOFED', 'watchPosition update', 'mock delivered (id=' + id + ')', 'Coordinates redacted', callerHint);
                      try { current.success(makePosition()); } catch (e) {}
                    }
                  }, 15);
                }
                window.__openBrowserGeoWatchers[id] = entry;
                return id;
              };

              var overrideClear = function(id) {
                var callerHint = captureGeoCaller();
                if (window.__openBrowserGeoWatchers && window.__openBrowserGeoWatchers[id]) {
                  pushGeoTel('SPOOFED', 'geolocation.clearWatch', 'mock watcher id=' + id, '', callerHint);
                  var entry = window.__openBrowserGeoWatchers[id];
                  if (entry.timer != null) clearTimeout(entry.timer);
                  delete window.__openBrowserGeoWatchers[id];
                  return;
                }
                pushGeoTel('SPOOFED', 'geolocation.clearWatch', 'native watcher id=' + id, '', callerHint);
                if (window.__openBrowserOrigGeo) {
                  if (window.__openBrowserOrigGeo.protoClear && this) {
                    return window.__openBrowserOrigGeo.protoClear.call(this, id);
                  }
                  return window.__openBrowserOrigGeo.clearWatch(id);
                }
              };

              // Patch Geolocation.prototype first, then safe instance fallback
              if (geoProto) {
                try {
                  Object.defineProperty(geoProto, 'getCurrentPosition', {
                    value: overrideGet,
                    configurable: true,
                    writable: true
                  });
                  Object.defineProperty(geoProto, 'watchPosition', {
                    value: overrideWatch,
                    configurable: true,
                    writable: true
                  });
                  Object.defineProperty(geoProto, 'clearWatch', {
                    value: overrideClear,
                    configurable: true,
                    writable: true
                  });
                } catch (e) {}
              }
              try {
                Object.defineProperty(geoObj, 'getCurrentPosition', {
                  value: overrideGet,
                  configurable: true,
                  writable: true
                });
                Object.defineProperty(geoObj, 'watchPosition', {
                  value: overrideWatch,
                  configurable: true,
                  writable: true
                });
                Object.defineProperty(geoObj, 'clearWatch', {
                  value: overrideClear,
                  configurable: true,
                  writable: true
                });
              } catch (e) {
                try {
                  geoObj.getCurrentPosition = overrideGet;
                  geoObj.watchPosition = overrideWatch;
                  geoObj.clearWatch = overrideClear;
                } catch (e2) {}
              }

              // Immediately dispatch updated coordinates to any active watchPosition listeners
              var updatedPos = makePosition();
              Object.keys(window.__openBrowserGeoWatchers).forEach(function(k) {
                var entry = window.__openBrowserGeoWatchers[k];
                if (entry && typeof entry.success === 'function') {
                  if (entry.timer != null) {
                    clearTimeout(entry.timer);
                    entry.timer = null;
                  }
                  try { entry.success(updatedPos); } catch (e) {}
                }
              });
            })();
        """.trimIndent()
    }

    fun buildDisableScript(): String = """
        (function() {
          'use strict';
          if (window.__openBrowserMockGeoState) {
            window.__openBrowserMockGeoState.enabled = false;
          }
          try {
            if (typeof window.__obPushTelemetry === 'function') {
              window.__obPushTelemetry('LOCATION', 'SPOOFED', 'Mock location override', 'enabled=false', 'Restored native browser geolocation', '');
            } else {
              var fb = window.__obGeoFallbackTel || [];
              if (fb.length < 120) {
                fb.push({ category: 'LOCATION', severity: 'SPOOFED', frame: (window === window.top) ? 'top' : 'iframe', target: 'Mock location override', value: 'enabled=false', detail: 'Restored native browser geolocation', caller: '', hits: 1 });
                try { Object.defineProperty(window, '__obGeoFallbackTel', { value: fb, configurable: true, writable: true, enumerable: false }); } catch (_) { window.__obGeoFallbackTel = fb; }
              }
            }
          } catch (_) {}
          if (window.__openBrowserGeoWatchers) {
            Object.keys(window.__openBrowserGeoWatchers).forEach(function(k) {
              var entry = window.__openBrowserGeoWatchers[k];
              if (entry && entry.timer != null) {
                clearTimeout(entry.timer);
              }
            });
            window.__openBrowserGeoWatchers = {};
          }
          if (window.__openBrowserOrigPermProtoQuery && navigator.permissions) {
            try {
              var permProto = Object.getPrototypeOf(navigator.permissions);
              if (permProto) {
                Object.defineProperty(permProto, 'query', {
                  value: window.__openBrowserOrigPermProtoQuery,
                  configurable: true,
                  writable: true
                });
              }
            } catch (e) {}
          }
          if (window.__openBrowserOrigPermQuery && navigator.permissions) {
            try {
              Object.defineProperty(navigator.permissions, 'query', {
                value: window.__openBrowserOrigPermQuery,
                configurable: true,
                writable: true
              });
            } catch (e) {}
          }
          if (window.__openBrowserOrigGeo && navigator.geolocation) {
            var geoObj = navigator.geolocation;
            var geoProto = (typeof Geolocation !== 'undefined' && Geolocation.prototype)
              ? Geolocation.prototype
              : Object.getPrototypeOf(geoObj);
            if (geoProto) {
              try {
                if (window.__openBrowserOrigGeo.protoGet) {
                  Object.defineProperty(geoProto, 'getCurrentPosition', {
                    value: window.__openBrowserOrigGeo.protoGet,
                    configurable: true,
                    writable: true
                  });
                }
                if (window.__openBrowserOrigGeo.protoWatch) {
                  Object.defineProperty(geoProto, 'watchPosition', {
                    value: window.__openBrowserOrigGeo.protoWatch,
                    configurable: true,
                    writable: true
                  });
                }
                if (window.__openBrowserOrigGeo.protoClear) {
                  Object.defineProperty(geoProto, 'clearWatch', {
                    value: window.__openBrowserOrigGeo.protoClear,
                    configurable: true,
                    writable: true
                  });
                }
              } catch (e) {}
            }
            try {
              Object.defineProperty(geoObj, 'getCurrentPosition', {
                value: window.__openBrowserOrigGeo.getCurrentPosition,
                configurable: true,
                writable: true
              });
              Object.defineProperty(geoObj, 'watchPosition', {
                value: window.__openBrowserOrigGeo.watchPosition,
                configurable: true,
                writable: true
              });
              Object.defineProperty(geoObj, 'clearWatch', {
                value: window.__openBrowserOrigGeo.clearWatch,
                configurable: true,
                writable: true
              });
            } catch (e) {}
          }
        })();
    """.trimIndent()
}

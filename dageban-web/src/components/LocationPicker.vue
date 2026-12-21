<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import 'vant/es/toast/style'
import { YUELU_BOUNDS } from '@/constants/schools'
import { isInYueluBounds } from '@/utils/geo'
import { hasAmapKey, loadAmap } from '@/platform/amap'
import { resolveUserLocation } from '@/platform/geolocation'

const props = defineProps({
  schoolCode: { type: String, default: 'HNU' },
  modelValue: {
    type: Object,
    default: () => ({ poiId: '', locationName: '', address: '', lat: null, lng: null })
  }
})

const emit = defineEmits(['update:modelValue'])

const mapEl = ref(null)
const mapReady = ref(false)
const mapError = ref('')
const keyword = ref('')
const searching = ref(false)
const pois = ref([])
const searchTip = ref('')
const boundsError = ref('')

const locLoading = ref(true)
const userLocation = ref({ status: 'pending', lat: null, lng: null, message: '' })

let mapInstance = null
let markerInstance = null
let placeSearch = null
let geocoder = null
let amapGlobal = null

function updateLocation(patch) {
  emit('update:modelValue', { ...props.modelValue, ...patch })
}

function moveMarker(lng, lat) {
  if (!mapInstance || !amapGlobal) return
  if (!markerInstance) {
    markerInstance = new amapGlobal.Marker({ position: [lng, lat] })
    mapInstance.add(markerInstance)
  } else {
    markerInstance.setPosition([lng, lat])
  }
  mapInstance.setCenter([lng, lat])
}

function selectPoi(poi) {
  const lat = Number(Number(poi.location?.lat ?? poi.lat).toFixed(6))
  const lng = Number(Number(poi.location?.lng ?? poi.lng).toFixed(6))
  if (!isInYueluBounds(lat, lng)) {
    boundsError.value = `「${poi.name}」超出岳麓山大学城范围（纬度 28.13–28.22，经度 112.90–112.98），请重选`
    return
  }
  boundsError.value = ''
  moveMarker(lng, lat)
  updateLocation({
    poiId: poi.id || '',
    locationName: (poi.name || '').slice(0, 100),
    address: (typeof poi.address === 'string' ? poi.address : '').slice(0, 200),
    lat,
    lng
  })
  pois.value = []
}

function runSearch() {
  const kw = keyword.value.trim()
  if (!kw || !placeSearch) return
  searching.value = true
  searchTip.value = ''
  boundsError.value = ''
  placeSearch.search(kw, (status, result) => {
    searching.value = false
    if (status === 'complete' && result?.poiList?.pois?.length) {
      pois.value = result.poiList.pois
    } else {
      pois.value = []
      searchTip.value = '未检索到匹配地点，请更换关键词或直接在地图上点击选点'
    }
  })
}

function pickMyCurrentLocation() {
  if (userLocation.value.status !== 'granted' || userLocation.value.lat == null) {
    showToast('请先开启定位权限')
    return
  }
  const lat = Number(Number(userLocation.value.lat).toFixed(6))
  const lng = Number(Number(userLocation.value.lng).toFixed(6))
  if (!isInYueluBounds(lat, lng)) {
    boundsError.value = '当前定位超出岳麓山大学城范围，请在地图虚线框内搜索或点击选点'
    return
  }
  boundsError.value = ''
  moveMarker(lng, lat)
  if (geocoder) {
    geocoder.getAddress([lng, lat], (status, result) => {
      const formatted = status === 'complete' ? result?.regeocode?.formattedAddress || '' : ''
      const aois = result?.regeocode?.aois || []
      const name = (aois[0]?.name || formatted || '我的当前位置').slice(0, 100)
      updateLocation({ poiId: '', locationName: name, address: formatted.slice(0, 200), lat, lng })
    })
  } else {
    updateLocation({ poiId: '', locationName: '我的当前位置', address: '', lat, lng })
  }
}

async function initMap() {
  if (!mapEl.value || userLocation.value.status !== 'granted') return
  if (!hasAmapKey()) {
    mapError.value = '当前环境未配置高德地图 Key，无法加载地图选点；你仍可使用「使用当前定位」填入精确坐标。'
    return
  }
  mapError.value = ''
  try {
    const AMap = await loadAmap()
    amapGlobal = AMap
    const startLng = props.modelValue.lng ?? userLocation.value.lng
    const startLat = props.modelValue.lat ?? userLocation.value.lat
    mapInstance = new AMap.Map(mapEl.value, {
      zoom: 16,
      center: [startLng, startLat],
      resizeEnable: true
    })
    const boundsRect = new AMap.Polygon({
      path: [
        [YUELU_BOUNDS.minLng, YUELU_BOUNDS.minLat],
        [YUELU_BOUNDS.maxLng, YUELU_BOUNDS.minLat],
        [YUELU_BOUNDS.maxLng, YUELU_BOUNDS.maxLat],
        [YUELU_BOUNDS.minLng, YUELU_BOUNDS.maxLat]
      ],
      strokeColor: '#ff6b3d',
      strokeStyle: 'dashed',
      strokeWeight: 1.5,
      fillOpacity: 0.04,
      fillColor: '#ff6b3d',
      bubble: true
    })
    mapInstance.add(boundsRect)

    placeSearch = new AMap.PlaceSearch({ city: '长沙', citylimit: true, pageSize: 6 })
    geocoder = new AMap.Geocoder({ city: '长沙' })

    mapInstance.on('click', (e) => {
      const lat = Number(e.lnglat.getLat().toFixed(6))
      const lng = Number(e.lnglat.getLng().toFixed(6))
      if (!isInYueluBounds(lat, lng)) {
        boundsError.value = '所点位置超出岳麓山大学城范围，请在虚线框内选点'
        return
      }
      boundsError.value = ''
      moveMarker(lng, lat)
      geocoder.getAddress([lng, lat], (status, result) => {
        const formatted = status === 'complete' ? result?.regeocode?.formattedAddress || '' : ''
        const aois = result?.regeocode?.aois || []
        const name = (aois[0]?.name || formatted || `选点 (${lat}, ${lng})`).slice(0, 100)
        updateLocation({ poiId: '', locationName: name, address: formatted.slice(0, 200), lat, lng })
      })
    })
    mapReady.value = true
  } catch (err) {
    mapError.value = err?.message || '高德地图加载失败，请检查网络或刷新重试'
  }
}

function destroyMap() {
  if (mapInstance) {
    mapInstance.destroy()
    mapInstance = null
    markerInstance = null
    mapReady.value = false
  }
}

async function requestLocation({ notifyOnFail = false } = {}) {
  locLoading.value = true
  destroyMap()
  const res = await resolveUserLocation({ requestPermission: true })
  userLocation.value = res
  locLoading.value = false
  if (res.status === 'granted') {
    setTimeout(initMap, 0)
  } else if (notifyOnFail) {
    showToast(res.message || '请开启定位权限后重试')
  }
}

onMounted(() => {
  requestLocation()
})
onBeforeUnmount(destroyMap)
</script>

<template>
  <div class="picker" data-testid="location-picker">
    <div class="picker-head">
      <span class="picker-label">集合地点（岳麓山大学城内）</span>
      <button
        v-if="userLocation.status === 'granted'"
        type="button"
        class="mode-toggle"
        data-testid="use-current-location"
        @click="pickMyCurrentLocation"
      >
        📍 使用当前定位
      </button>
    </div>

    <div v-if="locLoading" class="locked-box">
      <van-loading size="20px">正在获取定位权限…</van-loading>
    </div>

    <div v-else-if="userLocation.status !== 'granted'" class="locked-box" data-testid="location-locked-panel">
      <div class="locked-title">需要开启定位权限</div>
      <p class="locked-desc">
        {{ userLocation.message || '未开启定位权限时暂不提供地图选点与位置服务（不使用学校中心坐标估算，避免定位偏差）。' }}
      </p>
      <van-button
        round
        size="small"
        type="primary"
        data-testid="request-location-btn"
        @click="requestLocation({ notifyOnFail: true })"
      >
        请求开启定位权限
      </van-button>
    </div>

    <template v-else>
      <p v-if="mapError" class="picker-warn">{{ mapError }}</p>

      <div class="search-row">
        <input
          v-model="keyword"
          type="text"
          class="search-input"
          placeholder="搜索地点（如 东方红广场、登高路、天马）"
          data-testid="amap-keyword"
          @keyup.enter.prevent="runSearch"
        />
        <button type="button" class="search-btn" :disabled="searching || !mapReady" data-testid="amap-search" @click="runSearch">
          {{ searching ? '搜索中' : '搜索' }}
        </button>
      </div>
      <ul v-if="pois.length" class="poi-list" data-testid="amap-pois">
        <li v-for="poi in pois" :key="poi.id || poi.name" class="poi-item" @click="selectPoi(poi)">
          <strong>{{ poi.name }}</strong>
          <span>{{ poi.address || '岳麓区' }}</span>
        </li>
      </ul>
      <p v-if="searchTip" class="picker-warn">{{ searchTip }}</p>
      <p v-if="boundsError" class="picker-error" data-testid="bounds-error">{{ boundsError }}</p>
      <div ref="mapEl" class="map-box" data-testid="amap-container" />
      <div v-if="modelValue.locationName" class="picked-bar" data-testid="picked-location">
        <strong>已选：{{ modelValue.locationName }}</strong>
        <span v-if="modelValue.lat != null">（{{ modelValue.lat }}, {{ modelValue.lng }}）</span>
      </div>
    </template>
  </div>
</template>

<style scoped>
.picker {
  padding: 12px;
  border-radius: 12px;
  background: #fff;
}

.picker-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.picker-label {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.mode-toggle {
  border: none;
  background: transparent;
  color: var(--dz-primary);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.locked-box {
  padding: 20px 14px;
  border-radius: 10px;
  background: #fafafa;
  border: 1px dashed #dcdee0;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 8px;
}

.locked-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.locked-desc {
  margin: 0 0 4px;
  font-size: 12px;
  line-height: 1.6;
  color: #646566;
}

.search-row {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}

.search-input {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  font-size: 13px;
}

.search-btn {
  padding: 0 14px;
  border: none;
  border-radius: 8px;
  background: var(--dz-primary);
  color: #fff;
  font-size: 13px;
  cursor: pointer;
}

.search-btn:disabled {
  opacity: 0.5;
}

.poi-list {
  list-style: none;
  margin: 0 0 8px;
  padding: 0;
  max-height: 160px;
  overflow-y: auto;
  border: 1px solid #ebedf0;
  border-radius: 8px;
}

.poi-item {
  padding: 8px 10px;
  border-bottom: 1px solid #f2f3f5;
  display: flex;
  flex-direction: column;
  gap: 2px;
  cursor: pointer;
  font-size: 13px;
}

.poi-item:last-child {
  border-bottom: none;
}

.poi-item span {
  font-size: 11px;
  color: #969799;
}

.map-box {
  width: 100%;
  height: 220px;
  border-radius: 10px;
  overflow: hidden;
  background: #f2f3f5;
}

.picked-bar {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff4ef;
  font-size: 12px;
  color: #1f1f24;
}

.picker-warn {
  margin: 0 0 8px;
  font-size: 12px;
  color: #d46b08;
}

.picker-error {
  margin: 0 0 8px;
  font-size: 12px;
  color: #ee0a24;
}
</style>

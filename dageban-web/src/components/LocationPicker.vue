<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { getSchoolCenter, YUELU_BOUNDS } from '@/constants/schools'
import { isInYueluBounds } from '@/utils/geo'
import { hasAmapKey, loadAmap } from '@/platform/amap'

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
const manualMode = ref(!hasAmapKey())
const keyword = ref('')
const searching = ref(false)
const pois = ref([])
const searchTip = ref('')
const boundsError = ref('')

let mapInstance = null
let markerInstance = null
let placeSearch = null
let geocoder = null
let amapGlobal = null

const center = computed(() => getSchoolCenter(props.schoolCode))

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
      searchTip.value = '未检索到地点或高德检索异常，可点击地图选点或切换手动填写'
    }
  })
}

async function initMap() {
  if (!mapEl.value || manualMode.value) return
  mapError.value = ''
  try {
    const AMap = await loadAmap()
    amapGlobal = AMap
    const startLng = props.modelValue.lng ?? center.value.lng
    const startLat = props.modelValue.lat ?? center.value.lat
    mapInstance = new AMap.Map(mapEl.value, {
      zoom: 15,
      center: [startLng, startLat],
      resizeEnable: true
    })
    // 绘制岳麓山大学城允许范围虚线框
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
    mapError.value = err?.message || '高德地图加载失败，已自动切换手动填地点模式'
    switchManual(true)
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

function switchManual(toManual) {
  manualMode.value = toManual
  boundsError.value = ''
  if (toManual) {
    destroyMap()
    // 手动兜底模式清空坐标，由服务端按所属学校默认中心坐标兜底
    updateLocation({ poiId: '', lat: null, lng: null })
  } else {
    setTimeout(initMap, 0)
  }
}

watch(() => props.schoolCode, () => {
  if (mapInstance && props.modelValue.lat == null) {
    mapInstance.setCenter([center.value.lng, center.value.lat])
  }
})

onMounted(() => {
  if (!manualMode.value) initMap()
})
onBeforeUnmount(destroyMap)
</script>

<template>
  <div class="picker" data-testid="location-picker">
    <div class="picker-head">
      <span class="picker-label">集合地点（岳麓山大学城内）</span>
      <button type="button" class="mode-toggle" data-testid="toggle-manual-location" @click="switchManual(!manualMode)">
        {{ manualMode ? '切换高德地图选点' : '改用手动填地点' }}
      </button>
    </div>

    <p v-if="mapError" class="picker-warn">{{ mapError }}</p>

    <template v-if="!manualMode">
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

    <div v-else class="manual-box" data-testid="manual-location-box">
      <p class="manual-hint">手动模式将使用所属学校默认中心坐标（{{ center.landmark }}：{{ center.lat }}, {{ center.lng }}）估算距离。</p>
      <van-field
        :model-value="modelValue.locationName"
        name="locationName"
        label="地点名称"
        maxlength="100"
        placeholder="例如：湖大南校区图书馆门口"
        @update:model-value="(val) => updateLocation({ locationName: val })"
      />
      <van-field
        :model-value="modelValue.address"
        name="address"
        label="补充说明"
        maxlength="200"
        placeholder="选填，如 1 楼大厅集合"
        @update:model-value="(val) => updateLocation({ address: val })"
      />
    </div>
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
  cursor: pointer;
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

.manual-hint {
  margin: 0 0 8px;
  font-size: 12px;
  color: #969799;
  line-height: 1.5;
}

.manual-box :deep(.van-cell) {
  padding-left: 0;
  padding-right: 0;
}
</style>

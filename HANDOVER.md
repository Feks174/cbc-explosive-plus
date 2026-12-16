# Отчёт для продолжения работы (handover) — cbccontraptiondamage

Дата: сессия после версии 1.15.0. Версия **1.16.0** — текущая.

## 0. 1.16.0: снаряды против SAB-брони, ТНТ-пробитие, крафт композита, переводы

Запрос пользователя (выполнен строго по списку). Новое:

1. **ArmorTiers.java** — классификация блоков SAB по ID (шаблоны, т.к. SAB закрыт):
   namespace `sab`/`s_a_b` или путь содержит `steel`; COMPOSITE = путь содержит
   `composite`; HEAVY = `hardsteel`/`hard_steel`/`nickel` (никелевая = тяжёлая по свойствам,
   п.7 запроса); остальное SAB = SAB_ARMOR.
2. **CannonArmorPenetrationMixin** (target: AbstractBigCannonProjectile.calculateBlockPenetration,
   @Inject HEAD cancellable, без @Shadow):
   - solid_shot vs HEAVY — STOP (не пробивает тяжёлую броню), репликация ванильного
     стоп-сплэша power 2 в spallLoc = hit + 2*vel (impactPos не выставляется - см. риски);
   - ap_shell vs HEAVY — STOP + взрыв power 1/1 в точке контакта («радиус 1 от себя»);
   - composite: ap_shot пробивает 2 блока подряд (@Unique счётчик depth, сброс на любом
     не-composite), ap_shell — 1 блок; дальше STOP со сплэшем power 2.
   - Если миксин не найдёт метод (require по умолчанию 1 в injectors) — краш при запуске,
     проверить лог.
3. **TNTArmorBreach** (NeoForge ExplosionEvent.Detonate): если источник PrimedTnt или
   MinecartTNT: composite убирается из списка разрушений; вся прочая SAB-броня в сфере
   радиуса взрыва ДОБАВЛЯЕТСЯ к разрушению (мир + plot-пространство через
   CBCCompatTransformers.transformBlockPos). Обязателен chunk-guard
   `hasChunk(x>>4, z>>4)` (урок 1.14.3). Explosion.radius/getDirectSourceEntity —
   проверить существование при компиляции.
4. **Крафт композита** (data/cbccontraptiondamage/recipe/): create:compacting,
   5x tfmg:heavy_plate -> композитный блок (тяжёлая = 4 плиты, +30% = 5.2, округлено до 5).
   Два файла под варианты ID результата: sab:composite_block и sab:composite_steel_block.
5. **Переводы ru_ru.json**: шаблонные ключи block.sab.* и block.s_a_b.* для
   тяжёлой/композитной/никелевой брони + 16 цветных вариантов + ступени/плиты.
   Лишние ключи безвредны; точные ID блоков SAB не проверены (мод закрыт) — при
   неверных ID запросить у пользователя F3+H.

Риски: ID блоков SAB и tfmg:heavy_plate не подтверждены; Explosion.radius;
 mixin target calculateBlockPenetration существует в CBC 5.11.7 (проверено по исходникам GitHub Cannoneers-of-Create/CreateBigCannons).


Дата: сессия после версии 1.14.5. Версия **1.15.0** — точка отката.

## 1. Текущее состояние мода (1.15.0)

**Решение пользователя:** все кастомные изменения повреждений ОТМЕНЕНЫ. Урон повсюду —
стандартный CBC + Sable (ваниль). Таблица пробития брони SAB (3 матрицы шанс/глубина/радиус
14×6 из xlsx, 1.13.0–1.14.5) полностью удалена.

Мод теперь делает только три вещи:

1. **Принудительный серверный конфиг CBC** (`CbcContraptionDamage.java`, на Loading/Reloading):
   - `munitions.damageRestriction = ALL_DAMAGE` — урон работает везде, в т.ч. по физ-постройкам
     Sable и штуковинам Create (это и есть «приравнивание» к обычным блокам);
   - `cannons.bigCannonRecoilScale = 0`, `cannons.autocannonRecoilScale = 0` (отдача выключена).
2. **Наследование скорости снарядами от носителя** (`CarrierVelocity`, `SableCarrierVelocity`,
   `MountedBigCannonContraptionMixin` — fireShot/actuallyFireDropMortar,
   `MountedAutocannonContraptionMixin` — fireShot; @WrapOperation на addFreshEntity).
3. **Разборка wreck'ов гаечным ключом** (`WreckDisassembly` + `WreckDisassemblePayload` +
   client `ContraptionWrenchClientMixin`):Create'овский disassemble(), при неудаче —
   принудительный фолбэк (блоки в мир). Критерий: isStalled() или контрапшен с air от взрывов.

Оставшиеся миксины (mixins.json): MountedBigCannonContraptionMixin,
MountedAutocannonContraptionMixin (common), ContraptionWrenchClientMixin (client).
Все @WrapOperation с receiver: `original.call(level, projectile)` — НЕ повторять краш
1.12.2 (IncorrectArgumentCountException при первом выстреле).

## 2. Почему откатили (история баг-репортов 1.14.x)

- 1.14.0–1.14.2: таблица работала в мире, но по репортам правились механики (сплэш за бронёй,
  радиусы ТНТ, сеточная метрика).
- 1.14.3: краш/зависание — наш код читал блоки на plot-координатах (~20 млн) без чанков →
  синхронная генерация чанков → Aquifer AIOOBE. Урок: ЛЮБОЙ доступ к блокам по plot-коордам
  только через guard `level.getChunkSource().hasChunk(x>>4, z>>4)`.
- 1.14.4: Sable пере-проигрывает лучи взрывов в plot-координатах через тот же damageCalculator;
  исправлен пересчёт центра взрыва (`subLevel.logicalPose().transformPositionInverse(world)`
  → plot-space; проверено по исходникам Sable 2.0.6: pose = plot→world, inverse = world→plot).
- 1.14.5 (диагностика): репорт «фугас пробивал 3+ слоя тяжёлой брони без взрыва». Полный
  статический разбор показал: по коду таблицы это невозможно (t5 vs HE: шанс 0.05, глубина 1;
  ни один столбец не даёт 3+ слоя по t5). Все ID тяжёлой брони SAB 1.4.3 содержат `hardsteel`
  → tier 5 определяется верно. Причина не установлена (подозрения: старый jar, тихий провал
  @WrapOperation c require=0, неверный блок в панели). Диалог с пользователем прерван
  решением откатить всё к ваниле — баг стал неактуален (это ванильное поведение CBC).

## 3. Техническая база (проверено по декомпилятам CBC 5.11.7 и Sable 2.0.6)

- **Sable:** блоки физ-построек лежат в том же ServerLevel на plot-координатах (~20 млн).
  Хуки `ServerChunkCacheMixin` отдают plot-чанки без генерации (getChunkNow/getChunkFutureMainThread/
  hasChunk/getVisibleChunkIfPresent...). `SubLevel.getLevel()` → родительский уровень.
  `logicalPose()` = pose plot→world; `transformPositionInverse(world)` → plot.
  `clip_overwrite.BlockGetterMixin` пере-проигрывает лучи в plot-space и возвращает BlockHitResult
  в plot-координатах (location и blockPos). `getContaining(level, pos)` ждёт PLOT-координаты.
  `explosion.ExplosionMixin` пере-проигрывает лучи взрывов с тем же damageCalculator.
- **CBC кинетика:** `AbstractCannonProjectile.clipAndDamage` → `level().clip(...)` (Sable-clip) →
  `state = level().getChunkAt(blockResult.getBlockPos())` → `calculateBlockPenetration(projCtx,
  state, blockResult)`; точка для @WrapOperation — статический
  `BlockArmorPropertiesHandler.getProperties(state)` в `AbstractBigCannonProjectile`.
  PENETRATE = setBlock(AIR)+полёт дальше; STOP = сплэш `ImpactExplosion` на
  `spallLoc = hitLoc + vel.norm()*2` (2 блока ЗА бронёй — ваниль). Взрыватель: `onClip` →
  `detonate(ctx.getDetonationPositionForClip())`, `onImpact` → `detonate(hitResult.getLocation())`;
  без взрывателя снаряд — чистая кинетика, взрыва не будет вообще (canDetonate=false).
- **Ванильные взрывы:** лучи достают ~4.8 блока (16 сэмплов × 0.3) при любом радиусе.

## 4. Инфраструктура (важно!)

- Сборка ТОЛЬКО через CI: GitHub Actions, артефакты на странице прогона. Зависимости
  скачиваются curl'ом в libs/ (create 6.0.10, CBC 5.11.7, sable 2.0.6, sable-companion 1.6.0,
  ritchiesprojectilelib 2.1.2) + compileOnly в build.gradle.
- Push БЕЗ git remote: `git -C /workspace/cbccontraptiondamage -c credential.helper='!gh auth
  git-credential' push https://github.com/Feks174/cbc-explosive-plus.git main`
- Релиз = bump в 3 файлах: `gradle.properties` (mod_version), `neoforge.mods.toml` (version),
  `.github/workflows/build.yml` (имя артефакта).
- CI: `gh run list --repo Feks174/cbc-explosive-plus --limit 1 --json databaseId` →
  `gh run watch <id> --exit-status` → `gh run view <id> --log-failed` → артефакты через
  `gh api .../actions/runs/<id>/artifacts`.
- Sandbox: периодически сбрасывается; re-clone: `gh repo clone Feks174/cbc-explosive-plus
  /workspace/cbccontraptiondamage -- --depth 1`. CFR: `/tmp/tools/cfr.jar` + JRE
  `/tmp/tools/jdk-21.0.13.1+2-jre/bin/java` (перекачать при сбросе). Jar-ы: CBC
  `https://cdn.modrinth.com/data/GWp4jCJj/versions/bOiDu0LS/createbigcannons-5.11.7%2Bmc.1.21.1.jar`,
  SAB `.../VwYIUgbk/versions/BuGLo3zw/s_a_b-1.4.3-neoforge-1.21.1.jar`, rpl `.../B3pb093D/versions/hZ6B2Z0x/...`,
  sable `.../T9PomCSv/versions/...sable-neoforge-1.21.1-2.0.6.jar`.
- Java-код: write_file в `.new_Имя.java` + mv; `search_replace` надёжен; heredoc с `at = @At(...)`
  блокируется фильтром. Ответы пользователю — только на русском.

## 5. Прочие проекты пользователя (Feks174)

- **bntfix** (`Feks174/BNB-fix`, 1.0.22): готов + unified-сборка (BnT CE 3.1.0 patched +
  Tracks+ 1.0.6b7 patched + bntfix в одном jar). Ждёт финального теста. Патчи: вырезание
  конфликтных mixin'ов из tracks.mixins.json (WheelMount*), блокировка 7 предметов tracks:*,
  heap-хинт в логе.
- **vestcrafts** (`Feks174/vesta_crafts`, 1.3.2): готов.
- **cbccombatsettings**: готов локально `/workspace/cbccombatsettings`, ждёт имени репозитория.
- Прочее: trackstweaks, cbccompactmountfix, copycatscrashfix, tracksframes — ждут теста.
- Память ПК пользователя: советовать 12288 МБ + G1-флаги (сейчас выделено 16384, при меньшем
  падает FPS; RTX 3070, Ryzen 5 2600, 32 ГБ).

## 6. Если пользователь захочет вернуть таблицу

Вся логика есть в git-истории этого репо до коммита 1.15.0 включительно (матрицы — в
`ArmorTiers.java` на теге 1.14.4/1.14.5, координатные фиксы — в ExplosionDamageCalculatorMixin
и ContraptionDamageHandler 1.14.4). Точки входа для повторного внедрения описаны в §3.

---

## Дополнение 1.16.0 (фикс CI и реальные ID SAB, та же сессия)

CI трижды падал на компиляции. Причины и исправления (API сверены по jar-ам: Mojang
маппинги 1.21.1, neoforge-21.1.266-universal, CBC 5.11.7 декомпилирован CFR):

1. `Explosion.radius` приватный в 1.21.1 → метод-аксессор `radius()` (mojmap, record-style).
2. `ExplosionEvent.Detonate.getBlocks()` не существует → `getAffectedBlocks()`
   (возвращает `explosion.getToBlow()`; список можно менять - событие срабатывает ДО
   разрушения блоков, проверено по патчу NeoForge 1.21.1 Explosion.java). Второй
   валидный вариант: `getToBlow()`.
3. `CBCCfgMunitions.GriefState` тянет `net.createmod.catnip.config.ConfigBase`
   (catnip НЕ в compile classpath) → проверка griefState убрана. Безопасно: мод
   принудительно ставит munitions.damageRestriction=ALL_DAMAGE.
4. `setBlock` при PENETRATE теперь с флагами 11 (как в ванильном CBC), не 3.

**Реальные ID SAB 1.4.3** (jar скачан с Modrinth, VwYIUgbk/BuGLo3zw, namespace `s_a_b`):
- композит = `s_a_b:copmositearmor` (ОПЕЧАТКА в SAB! не "composite");
- тяжёлая = `hardsteelblock` + {color}hardsteelblock + camo/colored-варианты;
- никель = `s_a_b:nickelalloysteel`; ArmourTiers обновлён (copmosite|composite).
- Старые рецепты (sab:composite_block / sab:composite_steel_block) удалены,
  новый: data/cbccontraptiondamage/recipe/copmositearmor.json - create:compacting,
  superheated, 4x s_a_b:steelblock + 3x tfmg:heavy_plate -> s_a_b:copmositearmor
  (тяжёлая = 3 steelblock + 2 heavy_plate; +30% = 3.9/2.6 -> 4/3).
- Свойства: data/s_a_b/block_armor/nickelalloysteel.json = {"toughness":37,"hardness":2}
  (равно hardsteelblock.json из SAB) - приравнивание никеля к тяжёлой.
- ru_ru.json: 256 ключей block.s_a_b.* по реальным ID (семейства steel/doublesteel/
  lightsteel/hardsteel + copmosite + nickel + цветные/камуфляжные варианты), старые
  шаблонные block.sab.* удалены. Буквенные блоки brass_*/letter не переводились.

Проверено по декомпиляту CBC 5.11.7: STOP-сплэш создаётся ВНУТРИ
calculateBlockPenetration (ветка !blockBroken), поэтому миксин корректно дублирует
его через handleCustomExplosion; вызывающий clipAndDamage при PENETRATE блок сам
НЕ ломает (ломает метод calculateBlockPenetration) - setBlock в миксине обязателен;
при STOP вызывающий обнуляет скорость и останавливает снаряд сам.

---

## 1.16.1: оптимизация повреждений + аудит багов (следующая сессия)

Аудит всех повреждений (код сверен с декомпилятами CBC 5.11.7 и NeoForge 1.21.1):

1. **ArmorTiers**: кэш ConcurrentHashMap<Block, Tier> - классификация зависит только
   от блока; строковые проверки и поиск в реестре выполняются 1 раз на блок вместо
   каждого блока взрыва/попадания.
2. **TNTArmorBreach**: быстрый путь - 9x hasChunk вокруг центра плот-координат;
   если чанки плота не загружены (нет Sable-постройки, обычный случай), сканирование
   729 блоков не выполняется вовсе. Загруженные чанки - в LongOpenHashSet (1 раз),
   seen - LongOpenHashSet по BlockPos.asLong (было: HashSet<BlockPos> + List.contains).
   ChunkSource вынесен в локальную переменную. safeState принимает ServerChunkCache.
3. **CannonArmorPenetrationMixin**:
   - БАГ: счётчик глубины композита не сбрасывался на стальной/другой SAB-броне между
     композитными блоками - теперь сбрасывается на любом не-COMPOSITE тире (в начале
     метода);
   - БАГ (паритет с ванилью): STOP не выставлял protected impactPos - снаряд не
     "укладывался" у брони через groundProjectile на следующем тике (ваниль ставит
     impactPos в ветке STOP calculateBlockPenetration). Добавлен
     AbstractCannonProjectileAccessor (@Accessor("impactPos"), поле protected в
     AbstractCannonProjectile, декомпилят ACP.java:153; в tick() impactPos ->
     CBCCompatTransformers.groundProjectile). Зарегистрирован в mixins.json;
   - защита от NaN: dir.normalize() нулевого вектора давал бы NaN-координаты взрыва;
   - setBlock при PENETRATE: флаги 11 (ваниль), не 3.
4. **CarrierVelocity / SableCarrierVelocity / wreck-разборка**: багов не найдено
   (рефлексия инициализируется 1 раз, вызовы - только на выстрел, не на тик).
5. CbcContraptionDamage (конфиг) - без изменений.

Релиз 1.16.1: gradle.properties, neoforge.mods.toml, build.yml (артефакт
cbccontraptiondamage-1.16.1).

---

## 1.16.2: solid_shot не пробивает композит

Репорт пользователя (скриншот с "Тяжелый снаряд"): solid_shot пробивал композитную
броню. Причина: в CannonArmorPenetrationMixin для solid_shot vs COMPOSITE maxDepth=0
-> провал в ваниль, а ваниль пробивает copmositearmor (toughness 37, hardness 5).
Исправление: явное правило solid_shot vs COMPOSITE -> STOP (сплэш 2/2, impactPos,
как у других STOP). Правила снарядов теперь полные:
  - solid_shot: НЕ пробивает heavy И composite (STOP);
  - ap_shell: heavy -> STOP + взрыв радиус 1; composite -> пробивает 1 блок;
  - ap_shot: composite -> пробивает 2 блока подряд; heavy -> ваниль;
  - остальные снаряды -> ваниль.

---

## 1.17.0: правила взрывов против брони (запрос 5 пунктами)

1. **Динамит (ТНТ/вагонетка)**: броня кроме композитной ломается В ПРЯМУЮ
   (destroyBlock, с дропом в мире / без дропа в плот-пространстве) в сфере радиуса 1
   (диаметр 2 блока) от центра взрыва - в мире и в плот-пространстве Sable (штуковины
   CBC добиваются своим конвейером через damageRestriction=ALL_DAMAGE; у Create 6.0.10
   НЕТ конвейера разрушения блоков собранных штуковин от ванильных взрывов - проверено
   по jar Create). Броня дальше диаметра 2 и композит удаляются из toBlow (защита).
2. **Снаряды-бомбы**: все НЕ-ТНТ взрывы (снаряды CBC, бомбы Sable, криперы) не
   разрушают броню вообще (tier != NONE удаляется из toBlow) - урон броне только
   прямым попаданием по правилам тиров. Это и есть фикс "урона офизиченных снарядов
   как бомб".
3. **Explosion Overhaul 0.2.3.0** (есть у пользователя!): его Detonate-обработчик
   (ServerExplosionHandler) ПЕРЕСТРАИВАЕТ список разрушений (при async-кратерах -
   очищает и разрушает блоки сам). Решения:
   - наш слушатель Detonate теперь EventPriority.LOWEST (работает после EO, NORMAL);
   - пробитие динамитом - напрямую destroyBlock, не через toBlow;
   - ExplosionOverhaulCompat: рефлексией добавляем ВСЮ нашу броню в приватный
     ExplosionOverhaul.EXPLOSION_BLACKLIST (тот же список, что наполняется из
     config/explosionoverhaul/DestroyingBlacklist.json) на ServerAboutToStartEvent -
     кратеры EO не разрушают броню.
   - EO пропускает CBC-взрывы с radius <= 2 (наш взрыв каморника у тяжёлой брони
     не трогается) - проверено по декомпиляту EO.
4. **Незерит + незер-сталь = композит**: ArmorTiers - minecraft:netherite_block и
   createbigcannons:nethersteel_block -> COMPOSITE (тир: правила снарядов как у
   композита + иммунитет к взрывам/динамиту); свойства CBC block_armor: файлы
   data/minecraft/block_armor/netherite_block.json и
   data/createbigcannons/block_armor/nethersteel_block.json = {toughness:37,hardness:5}
   (ровно как data/s_a_b/block_armor/copmositearmor.json из SAB). Проверено по
   декомпиляту CBC BlockArmorPropertiesHandler: SimpleJsonResourceReloadListener("block_armor")
   читает ВСЕ namespace, ключ файла = registry key блока; тег-файлы - paths "tags/...".
5. **Никель = двуслойная броня по прочности**: data/s_a_b/block_armor/nickelalloysteel.json
   теперь {toughness:22,hardness:1} (двуслойная в CBC получает FALLBACK:
   toughness = explosionResistance блока = 22 (strength(28,22) из класса
   DoublesteelblockBlock), hardness = 1.0). Тир никеля остался HEAVY (правила снарядов
   прежние); НО: у никеля ванильная прочность блока 69/45 - сильнее всех - она не
   меняется (MCreator-блок, менялся бы миксином в SAB; по запросу менялась "прочность"
   в смысле CBC-свойств).
6. **Переименование (ru)**: "Броневой стальной блок" -> "Блок средней брони" (61 ключ),
   "Двойной стальной броневой блок" -> "Блок двуслойной брони" (61 ключ).
7. TNTArmorBreach.java удалён, вместо него ExplosionArmorHandler (то же событие,
   новая логика); CbcContraptionDamage регистрирует LOWEST + ServerAboutToStartEvent.


## 1.17.1 (фикс "нет урона по физ-постройкам" + рабочий крафт композита)

1. **ГЛАВНАЯ ПРИЧИНА «не работает крафт/броня»: папка data/ лежала в КОРНЕ
   репозитория**, а не в src/main/resources/ - moddev пакует в jar только
   src/main/resources, поэтому ВСЕ дата-файлы (block_armor переопределения
   незерита/незер-стали/никеля и compacting-рецепт) НИКОГДА не попадали в jar.
   Исправлено: data/ перенесена в src/main/resources/data/.
2. **Снаряды-бомбы снова наносят урон кораблям**: 1.17.0 в не-TNT ветке снимала
   из toBlow ВСЮ броню - корабли, собранные из бронеблоков, не получали вообще
   никакого урона. Теперь не-TNT взрывы снимают из toBlow только КОМПОЗИТ.
3. **Трансформация координат динамита исправлена**: CBCCompatTransformers.
   transformBlockPos (SableCompat.transformFromShip) делает ПЛОТ -> МИР, а 1.17.0
   использовал его как мир -> плот => мусорные координаты, динамит не пробивал
   броню физ-построек. Правильно: SableCarrierVelocity.worldToPlotBlock() -
   Sable.HELPER.getContaining(level, worldPos) -> subLevel.logicalPose() ->
   Pose3dc.transformPositionInverse(Vec3) -> Vec3 (метод в companion.jar есть,
   принимает Minecraft Vec3). worldToPlotBlock добавлен в SableCarrierVelocity.
4. **Explosion Overhaul: режим VANILLA для наших взрывов** (новое в
   ExplosionOverhaulCompat.injectSourceModes(), рефлексия): приватная карта
   ExplosionOverhaul.SOURCE_MODES (sourceId -> ExplosionSourceMode), константа
   VANILLA enum'а ExplosionSourceMode; наши id (все entity types namespace
   createbigcannons + minecraft:tnt + minecraft:tnt_minecart) -> VANILLA.
   В VANILLA EO-обработчик onExplosion делает ранний return (проверено по
   декомпиляту: ServerExplosionHandler.onExplosion, строка с getSourceMode ==
   VANILLA -> return) и НЕ трогает toBlow - урон по физ-постройкам идёт
   ванильным конвейером без потерь записей кораблей. Инжекция на
   ServerAboutToStartEvent (после EO commonSetup -> loadSourceModesFromJson,
   который делает SOURCE_MODES.clear() - поэтому раньше нельзя).
   ВНИМАНИЕ: EO проверяет sourceId = id entity type direct-source сущности;
   взрывы БЕЗ direct-source (sourceId="generic") EO продолжает обрабатывать
   сам (штатное поведение, не трогаем).
5. **Крафт композита за верстаком** (гарантированно виден в книге рецептов):
   data/cbccontraptiondamage/recipe/copmositearmor_craft.json -
   crafting_shapeless 4x s_a_b:steelblock + 3x tfmg:heavy_plate ->
   s_a_b:copmositearmor (1.21.1: папка "recipe" в единственном числе,
   result с ключом "id"). Create compacting-рецепт оставлен рядом
   (copmositearmor.json). У SAB собственного рецепта композита НЕТ вовсе
   (проверено grep по data/ sab.jar) - потому он и не крафтился.

## 1.17.2 (реальный фикс урона по физ-постройкам; 1.17.1 был неверным)

Разбор декомпилятов Sable 2.0.6 дал ИСТИННУЮ архитектуру плотов:
- блоки корабля лежат реальными блоками в том же ServerLevel, в чанках
  плот-области (LevelPlot.plotPos); ServerChunkCacheMixin (getChunkNow/
  hasChunk) перенаправляет чтение чанков в контейнер плотов, поэтому
  getBlockState/destroyBlock по плот-координатам работают как обычные;
- видимое положение корабля = logicalPose (плот -> мир);
- сущности, прилипшие к постройке, хранят координаты в ПЛОТ-пространстве
  (SableCompanion.getContaining(Level, Position) ищет плот ПО ЧАНКУ точки,
  т.е. в плот-координатах - поэтому pointVelocity для контрапшен-энтити
  корректен и НЕ менялся);
- ванильный взрыв БЛОКИ КОРАБЛЯ НЕ РАЗРУШАЕТ НИКОГДА: Sable's ExplosionMixin
  только вычитает прочность брони плота из мощности взрыва и даёт импульс.
  Разрушать блоки корабля взрывом должен сам мод.

Ошибки 1.17.1 (почему «не применилось»):
1. worldToPlotBlock вызывала getContaining(Level, МИРОВАЯ точка) - поиск по
   чанку в плот-пространстве => не тот плот/null => динамит не пробивал броню
   кораблей. Заменено на SableCarrierVelocity.plotBlastCenters(Level, мирТочка,
   radius): Sable.HELPER.getAllIntersecting(level, BoundingBox3d(AABB сферы
   взрыва)) -> для каждого плота logicalPose.transformPositionInverse(мирТочка)
   -> плот-BlockPos (канонический паттерн самого Sable - ActiveSableCompanion).
2. Снаряды-бомбы: даже после 1.17.1 корабли не разрушались взрывом - блоков
   корабля в toBlow НЕ БЫВАЕТ (взрыв идёт в мире). Добавлен plotBlast():
   для каждого плота в сфере взрыва разрушение в ПЛОТ-пространстве по правилам:
   - динамит: броня кроме композитной - в диаметре 2 (distSqr<=1), прочие
     блоки - в радиусе взрыва;
   - снаряды-бомбы: всё кроме композитной брони в радиусе взрыва;
   радиус ограничен 16, drops=true (равносильно ванили), guard hasChunk.
   Прямое пробитие breach() в мире оставлено как страховка на очищенный EO
   toBlow; World-space removeIf правила не изменились.

## 1.18.0 (формы разрушения брони динамитом + фикс проваливания ТНТ)

Запрос 1.18.0, уточнения подтверждены пользователем:
- формы разрушения брони применяются ТОЛЬКО к динамиту (ТНТ + ТНТ-вагонетка,
  равнозначны); снаряды-бомбы как в 1.17.2 (всё кроме композита в радиусе);
- композитная броня (и незерит/незер-сталь) при взрывах полностью неуязвима.

1. **ArmorTiers.Blast** (новый enum, отдельный от Tier - кинетические правила
   пробития снарядами не тронуты): CROSS (тяжёлая = hardsteel, крест 1 блока =
   6 соседних блоков), CUBE1 (никелевая = nickel + двуслойная = doublesteel,
   куб 3x3x3), CUBE2 (мешок с песком = sandbag, лёгкая = lightsteel, средняя =
   steelblock и прочая сталь SAB, куб 5x5x5), COMPOSITE (неуязвима). Порядок
   проверок важен: hardsteel/doublesteel содержат подстроку "steelblock".
   Идентификаторы сверены по jar SAB 1.4.3 (s_a_b:sandbag существует,
   цветные варианты = префиксы black/blue/.../camo*/colonial* в пути).
2. **ExplosionArmorHandler**: removeIf/breach/plotBlast для динамита используют
   формы tntDestroys() (мир + плот-пространство). Прочие (не броневые) блоки:
   динамит - в радиусе взрыва (ванильный конвейер в мире, plotBlast на плотах),
   снаряды - как раньше. tntDestroys: CROSS = манхэттен 1, CUBE1 = чебышёв 1,
   CUBE2 = чебышёв 2 (вложенные формы).
3. **Проваливание ТНТ сквозь блоки**: Sable в теге entity_type
   sable:retain_in_sub_level перечисляет сущности, которые НЕ выкидываются из
   плота (там есть minecraft:tnt_minecart, но НЕТ minecraft:tnt - проверено по
   декомпиляту + data/sable/tags). Наш дата-пак добавляет minecraft:tnt в этот
   тег (data/sable/tags/entity_type/retain_in_sub_level.json, replace:false -
   теги дата-паков сливаются) - подожжённый ТНТ перестаёт выкидываться
   (kickEntity) из плотов и держится на постройках, как вагонетки.
4. **TntFallGuard** (страховка, оба сценария "и там и там"): EntityTickEvent.Pre
   на сервере для PrimedTnt/MinecartTNT - если нижняя грань хитбокса погружена
   в верх твёрдого блока (коллизия потеряна), сущность поднимается на верх
   блока и гасится вертикальная скорость. Не триггерится на стоянии, рельсах,
   стенах (см. javadoc).

## 1.18.1 (фикс парсинга compacting-рецепта)

В latest.log пользователя: RecipeManager "Parsing error loading recipe
cbccontraptiondamage:copmositearmor" - JsonParseException "No key amount /
No key id in MapLike[{\"item\":\"s_a_b:copmositearmor\"}]". Create 6.0.10
(проверено по constant pool ProcessingOutput.CODEC) читает результат
обрабатывающих рецептов как ItemStack-кодек 1.21 (ключ "id" + "count"),
а не как ваниль-рецепты ("item"). Фикс: результат compacting-рецепта =
{"id": "s_a_b:copmositearmor", "count": 1}. Shapeless-крафт и block_armor
файлы парсятся без ошибок (в логе их нет). Остальные 19 битых рецептов
в логе - чужие моды (sab_tfmg_compat, tfmg), не наши.

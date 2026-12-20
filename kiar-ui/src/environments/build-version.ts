/**
 * The product version this dashboard was built as (ADR-0020).
 *
 * Gradle's `buildFrontend` passes the version derived from git to `ng build` as the define `KIAR_VERSION`. A build
 * outside Gradle (`ng serve`, `ng test`, `npm run build`) has no define and reports {@link DEV_VERSION}.
 */
declare const KIAR_VERSION: string | undefined;

/** The marker reported by a dashboard built outside Gradle. */
export const DEV_VERSION = 'dev';

/** The version of this dashboard build. */
export const BUILD_VERSION: string = typeof KIAR_VERSION === 'string' ? KIAR_VERSION : DEV_VERSION;

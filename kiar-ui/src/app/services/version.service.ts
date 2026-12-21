import {computed, inject, Injectable, signal} from "@angular/core";
import {DOCUMENT} from "@angular/common";
import {BuildInfo, InfoService} from "../../../openapi";
import {BUILD_VERSION, DEV_VERSION} from "../../environments/build-version";

/**
 * Decides whether the dashboard must warn that it runs against a server of another build (ADR-0020).
 *
 * @param frontend The version this dashboard was built as.
 * @param server The version reported by the server, or undefined while it is unknown.
 * @return True if both are known and differ, and the dashboard is not a development build.
 */
export function isVersionMismatch(frontend: string, server: string | undefined): boolean {
  return frontend !== DEV_VERSION && server !== undefined && server !== frontend;
}

/**
 * Knows the version of this dashboard build and of the server it talks to.
 *
 * The server's version is loaded at start and again whenever the tab becomes visible, so that a dashboard left open
 * across a deployment notices it.
 */
@Injectable({
  providedIn: 'root',
})
export class VersionService {
  /** The {@link InfoService} used to read the server's version. */
  private api = inject(InfoService);

  /** The {@link Document} whose visibility triggers a new check. */
  private document = inject(DOCUMENT);

  /** The version this dashboard was built as. */
  public readonly frontend: string = BUILD_VERSION;

  /** The {@link BuildInfo} of the server, once known. */
  private readonly _server = signal<BuildInfo | undefined>(undefined);

  /** A read-only signal of the server's {@link BuildInfo}, undefined until it is loaded. */
  public readonly server = this._server.asReadonly();

  /** A signal that is true when the dashboard should be reloaded because the server runs another build. */
  public readonly mismatch = computed(() => isVersionMismatch(this.frontend, this._server()?.version));

  constructor() {
    this.refresh();
    this.document.addEventListener('visibilitychange', () => {
      if (this.document.visibilityState === 'visible') this.refresh();
    });
  }

  /**
   * Loads the server's version. A failed request keeps the last known value; the check runs again on the next
   * visibility change.
   */
  public refresh() {
    this.api.getVersion().subscribe({
      next: info => this._server.set(info),
      error: () => { /* Server unreachable or rate-limited: nothing to compare. */ }
    });
  }
}

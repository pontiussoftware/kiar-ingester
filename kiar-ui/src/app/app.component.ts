import {Component, effect, inject} from '@angular/core';
import {AuthenticationService} from "./services/authentication.service";
import {Router} from "@angular/router";
import {MatDialog} from "@angular/material/dialog";
import {ProfileComponent} from "./components/session/user/profile.component";
import {LANGUAGES, LanguageService} from "./services/language.service";
import {VersionService} from "./services/version.service";
import {AboutComponent} from "./components/about/about.component";
import {MatSnackBar, MatSnackBarRef, TextOnlySnackBar} from "@angular/material/snack-bar";
import {TranslateService} from "@ngx-translate/core";

@Component({
    selector: 'app-root',
    templateUrl: './app.component.html',
    styleUrls: ['./app.component.scss'],
    standalone: false
})
export class AppComponent {
  /** The {@link AuthenticationService} used to query and change the login state. */
  private authentication = inject(AuthenticationService);

  /** The {@link MatDialog} service used to open dialogs. */
  private dialog = inject(MatDialog);

  /** The {@link Router} used for navigation. */
  private router = inject(Router);

  /** The {@link LanguageService} used to read and switch the UI language. */
  protected readonly language = inject(LanguageService);

  /** The languages offered in the language menu. */
  protected readonly languages = LANGUAGES;

  /** A signal of the current login status. */
  public readonly isLoggedIn = this.authentication.isLoggedIn

  /** A signal of the username of the currently active user. */
  public readonly username = this.authentication.username

  /** A signal that indicates, if current user is an admin. */
  public readonly isAdmin = this.authentication.isAdmin

  /** A signal that indicates, if current user is a manager (or higher). */
  public readonly isManager = this.authentication.isManager

  /** A signal that indicates, if current user is a viewer (or higher). */
  public readonly isViewer = this.authentication.isViewer

  /** The {@link VersionService} that knows the dashboard's and the server's version. */
  protected readonly version = inject(VersionService);

  /** The {@link MatSnackBar} used for the reload warning. */
  private snackBar = inject(MatSnackBar);

  /** The {@link TranslateService} used for the text of the reload warning. */
  private translate = inject(TranslateService);

  /** The open reload warning, if any. */
  private reloadWarning: MatSnackBarRef<TextOnlySnackBar> | undefined;

  constructor() {
    /* Warns, until the page is reloaded, when the server runs another build than this dashboard (ADR-0020). */
    effect(() => {
      const server = this.version.server()?.version;
      if (!this.version.mismatch() || this.reloadWarning !== undefined) return;
      const message = this.translate.instant('version.mismatch', {dashboard: this.version.frontend, server});
      this.reloadWarning = this.snackBar.open(message, this.translate.instant('common.action.reload'));
      this.reloadWarning.onAction().subscribe(() => window.location.reload());
      this.reloadWarning.afterDismissed().subscribe(() => this.reloadWarning = undefined);
    });
  }

  /**
   * Opens the about dialog with the versions of the dashboard and the server.
   */
  public about() {
    this.version.refresh();
    this.dialog.open(AboutComponent, {width: '600px'});
  }

  /**
   * Opens the user profile dialog.
   */
  public userProfile() {
    this.dialog.open(ProfileComponent, {width: '500px'})
  }

  /**
   * Logs the current user out.
   */
  public logout(): void {
    this.authentication.logout().subscribe(e => {
      void this.router.navigate(['login']);
    })
  }
}

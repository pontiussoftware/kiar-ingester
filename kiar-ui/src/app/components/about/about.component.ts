import {Component, inject} from '@angular/core';
import {DatePipe} from "@angular/common";
import {MatButton} from "@angular/material/button";
import {MatDialogActions, MatDialogClose, MatDialogContent, MatDialogTitle} from "@angular/material/dialog";
import {TranslatePipe} from "@ngx-translate/core";
import {VersionService} from "../../services/version.service";
import {LanguageService} from "../../services/language.service";

/**
 * Dialog showing the version of this dashboard and of the server, with the server's commit and commit time.
 */
@Component({
    selector: 'app-about',
    templateUrl: './about.component.html',
    styleUrls: ['./about.component.scss'],
    imports: [MatDialogTitle, MatDialogContent, MatDialogActions, MatDialogClose, MatButton, TranslatePipe, DatePipe]
})
export class AboutComponent {
  /** The {@link VersionService} providing both versions. */
  protected readonly version = inject(VersionService);

  /** The {@link LanguageService} providing the locale for the commit time. */
  protected readonly language = inject(LanguageService);
}
